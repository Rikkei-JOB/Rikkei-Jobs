import assert from 'node:assert/strict';
import { createHash, randomUUID } from 'node:crypto';
import fs from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';
import { Pool } from 'pg';
import { applyPlan } from '../src/engine/apply.mjs';
import { compensate, snapshot, validateBackup } from '../src/engine/backup.mjs';
import { inspectPublication, publishFile, reconcile } from '../src/engine/journal.mjs';
import { fingerprint, observeRows } from '../src/engine/plan.mjs';
import { installRegistry, listEntries, readDataset, saveDataset } from '../src/store/registry.mjs';
import { withDb } from './support/db.mjs';

const dataset = {
  env: 'demo', scopeId: 'shared', generation: 1, version: 'v1',
  size: 'compact', seed: 'test', anchor: '2028-02-29', state: 'READY',
};
const files = [
  ['profile_files', 'photo.png', Buffer.from([137, 80, 78, 71])],
  ['company_uploads', 'logo.jpg', Buffer.from([255, 216, 255])],
  ['recruitment_cvs', 'cv.pdf', Buffer.from('%PDF-1.7\nSample')],
  ['mock', 'data.json', Buffer.from('{"base":6}')],
];
const campus = Buffer.from(JSON.stringify({
  catalog: { version: 'old' }, rows: [{ lmsCode: 'S1', courseId: 'C1', grade: 9 }],
}));

async function fixture(t, fn) {
  const dir = await fs.mkdtemp(join(tmpdir(), 'sample-snapshot-'));
  t.after(() => fs.rm(dir, { recursive: true, force: true }));
  const root = join(dir, 'backups');
  await fs.mkdir(root);
  const volumes = {};
  for (const [name, file, bytes] of files) {
    volumes[name] = join(dir, name);
    await fs.mkdir(join(volumes[name], 'assets'), { recursive: true });
    await fs.writeFile(join(volumes[name], 'assets', file), bytes);
  }
  await withDb(async (pool, container) => {
    const script = await fs.readFile(new URL('../scripts/snapshot.sh', import.meta.url), 'utf8');
    await container.copyContentToContainer([{ content: script.replaceAll('\r\n', '\n'), target: '/tmp/snapshot.sh' }]);
    const env = { PGUSER: container.getUsername(), PGDATABASE: container.getDatabase() };
    async function exec(...command) {
      const result = await container.exec(command, { env });
      if (result.exitCode) throw new Error('Postgres command failed: ' + command[0]);
      return result.stdout;
    }
    async function upload(file) {
      const target = '/tmp/' + randomUUID();
      await container.copyContentToContainer([{ content: await fs.readFile(file), target, mode: 0o600 }]);
      return target;
    }
    async function postgres(mode, file) {
      const path = mode === 'dump' ? '/tmp/' + randomUUID() : await upload(file);
      await exec('sh', '/tmp/snapshot.sh', mode, path);
      if (mode === 'dump') {
        const bytes = Buffer.from(await exec('base64', path), 'base64');
        await fs.writeFile(file, bytes, { mode: 0o600, flag: 'wx' });
      }
    }
    const client = await pool.connect();
    try {
      await installRegistry(client);
      await saveDataset(client, dataset);
      await client.query(`
        CREATE TABLE contacts(id text PRIMARY KEY, name text, parent text REFERENCES contacts);
        INSERT INTO contacts VALUES ('team', 'protected', NULL)`);
      await fn({
        ...dataset, attemptId: randomUUID(), client, ids: new Map(),
        backup: { root, volumes, postgres, snapshotCampus: async () => campus },
      }, { dir, upload, exec, pool });
    } finally {
      client.release();
    }
  });
}

test('a custom snapshot restores the DB, registry, assets and live Campus rows in isolation', t => fixture(t, async (ctx, host) => {
  const backup = await snapshot(ctx, dataset);
  await validateBackup(backup);
  const { root } = backup;
  const manifest = JSON.parse(await fs.readFile(join(root, 'manifest.json'), 'utf8'));
  assert.equal(manifest.version, 'v1');
  assert.equal(manifest.attemptId, ctx.attemptId);
  if (process.platform !== 'win32') {
    for (const name of ['', 'manifest.json', 'database.dump', 'campus.json', 'profile_files/assets/photo.png']) {
      assert.equal((await fs.stat(join(root, name))).mode & 0o077, 0);
    }
  }
  await ctx.client.query('UPDATE contacts SET name=$1 WHERE id=$2', ['later', 'team']);
  await host.exec('createdb', '-T', 'template0', 'isolated');
  const dump = await host.upload(join(root, 'database.dump'));
  await host.exec('pg_restore', '--exit-on-error', '-d', 'isolated', dump);
  const restored = new Pool({ ...host.pool.options, password: host.pool.options.password, database: 'isolated' });
  try {
    assert.deepEqual(await readDataset(restored, ctx), dataset);
    assert.deepEqual((await restored.query('SELECT name FROM contacts')).rows, [{ name: 'protected' }]);
    assert.deepEqual((await ctx.client.query('SELECT name FROM contacts')).rows, [{ name: 'later' }]);
  } finally {
    await restored.end();
  }
  const target = join(host.dir, 'isolated');
  await fs.cp(root, target, { recursive: true });
  for (const [name, file, bytes] of files) {
    assert.deepEqual(await fs.readFile(join(target, name, 'assets', file)), bytes);
  }
  const state = JSON.parse(await fs.readFile(join(target, 'campus.json'), 'utf8'));
  assert.deepEqual(state.rows, [{ lmsCode: 'S1', courseId: 'C1', grade: 9 }]);
  assert.equal(state.catalog.version, 'old');
}));

test('brokenSnapshot blocks writes on omitted sources, changed CV, dump, or manifest', t => fixture(t, async ctx => {
  const missingCampus = await snapshot(ctx, dataset);
  let writes = 0;
  for (const file of ['campus.json', 'recruitment_cvs/assets/cv.pdf', 'database.dump', 'manifest.json']) {
    const path = join(missingCampus.root, file);
    const original = await fs.readFile(path);
    if (file === 'campus.json') await fs.unlink(path);
    else await fs.writeFile(path, Buffer.alloc(original.length));
    await assert.rejects(validateBackup(missingCampus).then(() => writes++), /INCOMPLETE/);
    await fs.writeFile(path, original);
  }
  await fs.rename(join(missingCampus.root, 'company_uploads'), join(missingCampus.root, 'unlisted'));
  await assert.rejects(validateBackup(missingCampus), /INCOMPLETE/);
  await assert.rejects(compensate(ctx, missingCampus, []), /INCOMPLETE/);
  assert.equal(writes, 0);
}));

test('snapshot refuses absent, overlapping, linked or changing sources and a corrupt or registry-free dump', t => fixture(t, async ctx => {
  const { root, volumes, postgres } = ctx.backup;
  const reject = async options => {
    await assert.rejects(snapshot({ ...ctx, backup: { ...ctx.backup, ...options } }, dataset), /INCOMPLETE/);
    assert.deepEqual(await fs.readdir(root), []);
  };
  await reject({ volumes: { ...volumes, mock: undefined } });
  await reject({ root: join(volumes.profile_files, 'assets') });
  await reject({ snapshotCampus: async () => Buffer.from('{"catalog":{}}') });
  const link = join(volumes.mock, 'linked');
  await fs.symlink(volumes.company_uploads, link, 'junction');
  await reject({});
  await fs.unlink(link);
  let calls = 0;
  await reject({ snapshotCampus: async () => ++calls === 1 ? campus : Buffer.from('{"catalog":{},"rows":[]}') });
  await reject({ postgres: async (mode, file) => {
    if (mode === 'dump') return fs.writeFile(file, 'PGDMPinvalid');
    return postgres(mode, file);
  } });
  await ctx.client.query('ALTER SCHEMA sample_data RENAME TO missing_registry');
  await reject({});
}));

const create = (id, parent = null) => ({
  action: 'create', item: {
    key: 'demo/contact/' + id, kind: 'contact', group: 'demo',
    dependsOn: parent ? ['demo/contact/' + parent] : [], data: { id, name: 'sample', parent },
  },
});
const contacts = {
  async apply({ client }, { item: { data } }) {
    await client.query('INSERT INTO contacts VALUES ($1,$2,$3)', [data.id, data.name, data.parent]);
    return { realId: data.id, fingerprint: fingerprint(data) };
  },
  async inspect({ client }, item) {
    const { rows } = await client.query('SELECT * FROM contacts WHERE id=$1', [item.data.id]);
    const refs = await client.query('SELECT * FROM contacts WHERE parent=$1', [item.data.id]);
    return observeRows(item, undefined, rows, refs.rows);
  },
  async compensate({ client }, op, receipt) {
    await client.query('DELETE FROM contacts WHERE id=$1', [receipt.realId]);
  },
};

test('compensation uses committed receipts in reverse order and refuses edits, references or borrowed ownership', t => fixture(t, async ctx => {
  const ops = [create('a'), create('b', 'a')];
  ctx.adapters = new Map([['contact', contacts]]);
  const backup = await snapshot(ctx, dataset);
  const result = await applyPlan(ctx, { orderedOps: ops, conflicts: [] }, ctx.adapters);
  assert.equal(result.exitCode, 0);
  const reject = async (context = ctx, receipts = ops) => {
    await assert.rejects(compensate(context, backup, receipts), /RECOVERY_REQUIRED/);
    assert.equal((await listEntries(ctx.client, ctx)).length, 2);
    assert.equal((await ctx.client.query('SELECT * FROM contacts')).rowCount, 3);
  };
  await reject({ ...ctx, generation: 2 });
  await reject({ ...ctx, attemptId: randomUUID() });
  await reject(ctx, [create('team')]);
  await reject(ctx, [create('b')]);
  await ctx.client.query("UPDATE contacts SET name='edited' WHERE id='b'");
  await reject();
  await ctx.client.query("UPDATE contacts SET name='sample' WHERE id='b'");
  await ctx.client.query("UPDATE contacts SET parent='b' WHERE id='team'");
  await reject();
  await ctx.client.query("UPDATE contacts SET parent=NULL WHERE id='team'");
  await ctx.client.query("UPDATE sample_data.entries SET fingerprint='other' WHERE real_id='b'");
  await reject();
  await ctx.client.query('UPDATE sample_data.entries SET fingerprint=$1 WHERE real_id=$2', [fingerprint(ops[1].item.data), 'b']);
  await compensate(ctx, backup, ops);
  assert.deepEqual(await listEntries(ctx.client, ctx), []);
  assert.deepEqual((await ctx.client.query('SELECT * FROM contacts')).rows,
    [{ id: 'team', name: 'protected', parent: null }]);
  assert.equal((await ctx.client.query('SELECT * FROM sample_data.operations')).rowCount, 2);
  const replay = await applyPlan(ctx, { orderedOps: ops, conflicts: [] }, ctx.adapters);
  assert.equal(replay.exitCode, 5);
  assert.equal(ctx.ids.size, 0);
}));

test('changing a file during pg_dump invalidates the entire snapshot', t => fixture(t, async ctx => {
  const { postgres, volumes, root } = ctx.backup;
  ctx.backup.postgres = async (mode, path) => {
    await postgres(mode, path);
    if (mode === 'dump') await fs.writeFile(join(volumes.mock, 'assets', 'data.json'), '{"changed":true}');
  };
  await assert.rejects(snapshot(ctx), /INCOMPLETE/);
  assert.deepEqual(await fs.readdir(root), []);
}));

test('inconclusive external evidence stops before dispatch and a lost inverse reply stays pending', t => fixture(t, async ctx => {
  const op = create('remote');
  const backup = await snapshot(ctx);
  let row, proof, observed;
  const api = {
    external: true,
    async apply({ operationKey }, { item }) {
      row = item.data;
      proof = { operationKey, realId: row.id, fingerprint: fingerprint(row) };
      return proof;
    },
    async inspect() {
      return { byId: row, byNaturalKey: row, fingerprint: row && fingerprint(row),
        references: [], proof: observed, absent: !row };
    },
    async compensate() {
      row = null;
      throw new Error('lost acknowledgement');
    },
  };
  ctx.adapters = new Map([['contact', api]]);
  const plan = { orderedOps: [op], conflicts: [] };
  assert.equal((await applyPlan(ctx, plan, ctx.adapters)).exitCode, 0);
  for (observed of [undefined, { ...proof, operationKey: 'another-operation' }]) {
    await assert.rejects(compensate(ctx, backup, [op]), /RECOVERY_REQUIRED/);
    assert.deepEqual(row, op.item.data);
  }
  observed = proof;
  await assert.rejects(compensate(ctx, backup, [op]), /RECOVERY_REQUIRED/);
  assert.equal(row, null);
  assert.deepEqual((await ctx.client.query('SELECT state,error_code FROM sample_data.operations')).rows,
    [{ state: 'RECOVERY_REQUIRED', error_code: 'COMPENSATING' }]);
  assert.equal((await listEntries(ctx.client, ctx)).length, 1);
  observed = undefined;
  assert.equal(await reconcile({ ...ctx, adapter: api }, op), 'ambiguous');
  await validateBackup(backup);
}));

test('a checked SQL inverse restores only a deleted record from its backup inside a transaction', t => fixture(t, async ctx => {
  const op = create('owned');
  const adapter = {
    ...contacts,
    async apply(scoped, change) {
      if (change.action !== 'delete') return contacts.apply(scoped, change);
      await scoped.client.query('DELETE FROM contacts WHERE id=$1', [change.entry.realId]);
      return change.entry;
    },
    async inspect(scoped, item) {
      assert.equal(scoped.client.getTransactionStatus(), 'T');
      return contacts.inspect(scoped, item);
    },
    async compensate(scoped, change, receipt, backup) {
      const path = join(backup.root, 'mock', 'before.json');
      await contacts.apply(scoped, { item: { data: JSON.parse(await fs.readFile(path, 'utf8')) } });
    },
  };
  ctx.adapters = new Map([['contact', adapter]]);
  const apply = orderedOps => applyPlan(ctx, { orderedOps, conflicts: [] }, ctx.adapters);
  assert.equal((await apply([op])).exitCode, 0);
  const [entry] = await listEntries(ctx.client, ctx);
  const deletion = { action: 'delete', entry, item: op.item };
  ctx.attemptId = randomUUID();
  const before = join(ctx.backup.volumes.mock, 'before.json');
  await fs.writeFile(before, JSON.stringify(op.item.data));
  const backup = await snapshot(ctx);
  assert.equal((await apply([deletion])).exitCode, 0);
  await fs.unlink(before);
  await ctx.client.query("UPDATE contacts SET name='new' WHERE id='team'");
  await compensate(ctx, backup, [deletion]);
  assert.deepEqual(await listEntries(ctx.client, ctx), [entry]);
  assert.deepEqual((await ctx.client.query('SELECT * FROM contacts ORDER BY id')).rows,
    [op.item.data, { id: 'team', name: 'new', parent: null }]);
}));

for (const scenario of ['identical replacement', 'missing witness', 'confirmed absence']) {
  test('external file recovery checks identity and absence with ' + scenario, t => fixture(t, async ctx => {
    const backup = await snapshot(ctx);
    const bytes = Buffer.from('owned file');
    const file = { file: 'owned.pdf', realId: 'cv', fingerprint: createHash('sha256').update(bytes).digest('hex') };
    ctx.files = { root: ctx.backup.volumes.recruitment_cvs };
    const path = join(ctx.files.root, file.file);
    const op = create('cv');
    let published, dispatched = false;
    const adapter = {
      external: true,
      async apply(scoped) {
        published = scoped.operationKey;
        if (scenario !== 'identical replacement') return publishFile(scoped, file, bytes);
        // A legacy receipt can name a file without recording inode evidence.
        await fs.writeFile(path, bytes);
        return file;
      },
      async inspect(scoped) {
        if (dispatched) return inspectPublication(scoped, file);
        const info = await fs.stat(path, { bigint: true });
        const proof = { ...file, operationKey: published };
        if (scenario !== 'identical replacement') {
          proof.fileIdentity = fingerprint({ device: info.dev, inode: info.ino, birth: info.birthtimeNs });
        }
        const row = { realId: file.realId };
        return { ...file, byId: row, byNaturalKey: row, references: [], proof };
      },
      async compensate() {
        dispatched = true;
        // A remote acknowledgement alone cannot prove the file was removed.
        if (scenario !== 'missing witness') await fs.unlink(path);
      },
    };
    ctx.adapters = new Map([['contact', adapter]]);
    assert.equal((await applyPlan(ctx, { orderedOps: [op], conflicts: [] }, ctx.adapters)).exitCode, 0);
    if (scenario === 'identical replacement') {
      await fs.rename(path, path + '.previous');
      await fs.writeFile(path, bytes);
    }
    if (scenario === 'confirmed absence') {
      await compensate(ctx, backup, [op]);
      assert.deepEqual(await listEntries(ctx.client, ctx), []);
      await assert.rejects(fs.stat(path), { code: 'ENOENT' });
    } else {
      await assert.rejects(compensate(ctx, backup, [op]), /RECOVERY_REQUIRED/);
      assert.deepEqual(await fs.readFile(path), bytes);
      assert.equal((await listEntries(ctx.client, ctx))[0].file, file.file);
      assert.equal(ctx.ids.get(op.item.key), file.realId);
      const status = (await ctx.client.query('SELECT state FROM sample_data.operations')).rows[0].state;
      assert.equal(status, scenario === 'missing witness' ? 'RECOVERY_REQUIRED' : 'DONE');
    }
  }));
}
