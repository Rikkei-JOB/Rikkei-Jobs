import assert from 'node:assert/strict';
import { createHash, randomUUID } from 'node:crypto';
import fs from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';
import { applyPlan } from '../src/engine/apply.mjs';
import { plan as buildPlan } from '../src/engine/plan.mjs';
import { clearPublication, inspectPublication, pendingOperations, publishFile, reconcile } from '../src/engine/journal.mjs';
import { installRegistry, listEntries, saveDataset } from '../src/store/registry.mjs';
import { withDb } from './support/db.mjs';

const dataset = {
  env: 'demo', scopeId: 'shared', generation: 1, version: 'v1',
  size: 'compact', seed: 'test', anchor: '2028-02-29', state: 'APPLYING',
};
const item = (id, dependsOn = []) => ({
  key: 'demo/contact/' + id, kind: 'contact', group: 'demo', dependsOn,
  data: { id, email: id + '@sample.rikkeijobs.test' },
});
const create = (id = '1', dependsOn) => ({ action: 'create', item: item(id, dependsOn) });
const plan = (...orderedOps) => ({ orderedOps, conflicts: [], digest: 'approved' });
const adapters = adapter => new Map([['contact', adapter]]);
const apply = (ctx, adapter, ...ops) => applyPlan(ctx, plan(...ops), adapters(adapter));
const retry = ctx => ({ ...ctx, ids: new Map() });
const fresh = ctx => ({ ...retry(ctx), attemptId: randomUUID() });

function fixture(fn) {
  return withDb(async pool => {
    const client = await pool.connect();
    try {
      await installRegistry(client);
      await saveDataset(client, dataset);
      await fn(fresh({ ...dataset, client }), pool);
    } finally {
      client.release();
    }
  });
}

const receipt = { realId: '1', fingerprint: 'checked' };
const absent = { byId: null, byNaturalKey: null, fingerprint: null, references: [], absent: true };

test('lostReply recovers from durable intent without duplicating a remote create', () => fixture(async (ctx, pool) => {
  let visible, observed, committed;
  const fakeApi = {
    external: true, creates: 0,
    async apply({ operationKey }, op) {
      visible = await pendingOperations({ ...ctx, client: pool });
      this.creates++;
      committed = operationKey;
      const row = op.item.data;
      observed = {
        byId: row, byNaturalKey: row, references: [], fingerprint: receipt.fingerprint,
        proof: { operationKey, ...receipt },
      };
      throw new Error('sensitive timeout');
    },
    async inspect() { return observed; },
  };
  const lost = await apply(ctx, fakeApi, create());
  assert.equal(lost.exitCode, 5);
  assert.doesNotMatch(JSON.stringify(lost), /sensitive|sample\.rikkeijobs/);
  assert.equal(visible.length, 1);
  assert.equal(visible[0].operationKey, committed);
  assert.equal(visible[0].attemptId, ctx.attemptId);
  assert.equal(visible[0].key, 'demo/contact/1');
  assert.equal(visible[0].version, 'v1');
  assert.deepEqual(await listEntries(pool, ctx), []);
  const resumed = retry(ctx);
  assert.equal((await apply(resumed, fakeApi, create())).exitCode, 0);
  assert.equal(resumed.ids.get('demo/contact/1'), '1');
  assert.deepEqual(await pendingOperations(ctx), []);
  assert.equal((await listEntries(pool, ctx))[0].fingerprint, 'checked');
  assert.equal((await apply(retry(ctx), fakeApi, create())).counts.created, 0);
  assert.equal(fakeApi.creates, 1);
  const ledger = (await pool.query('SELECT * FROM sample_data.operations')).rows;
  assert.doesNotMatch(JSON.stringify(ledger), /sensitive|sample\.rikkeijobs/);
}));

test('unknown outcomes, team collisions and changed proof cannot transfer ownership', () => fixture(async (ctx, pool) => {
  let seen, key, calls = 0;
  const adapter = {
    external: true,
    async apply({ operationKey }) { calls++; key = operationKey; throw new Error(); },
    async inspect() { return seen; },
  };
  assert.equal((await apply(ctx, adapter, create())).exitCode, 5);
  const row = item('1').data;
  const owned = { byId: row, byNaturalKey: row, references: [], fingerprint: 'checked' };
  const proof = { ...receipt, operationKey: key };
  for (seen of [
    { ...absent, absent: undefined }, owned,
    { ...owned, proof: { ...proof, operationKey: 'unrelated' } },
    { ...owned, proof, fingerprint: 'edited' },
    { ...owned, proof, byNaturalKey: { ...row, id: 'team' } },
    { ...owned, proof, byId: null },
  ]) {
    const ambiguous = await apply(retry(ctx), adapter, create());
    assert.equal(ambiguous.exitCode, 5);
    assert.equal((await pendingOperations(ctx))[0].state, 'RECOVERY_REQUIRED');
    assert.deepEqual(await listEntries(pool, ctx), []);
  }
  assert.equal(calls, 1);
  seen = { ...owned, proof };
  assert.equal(await reconcile({ ...ctx, adapter }, create()), 'done');
  assert.equal((await listEntries(pool, ctx)).length, 1);
}));

test('only proven absence retries an unchanged operation of the same attempt and version', () => fixture(async (ctx, pool) => {
  const keys = [];
  const adapter = {
    external: true,
    async apply({ operationKey }) {
      keys.push(operationKey);
      if (keys.length === 1) throw new Error('network unavailable');
      return receipt;
    },
    async inspect() { return absent; },
  };
  assert.equal((await apply(ctx, adapter, create())).exitCode, 5);
  assert.equal(await reconcile({ ...ctx, adapter }, create()), 'absent');
  assert.equal((await apply(fresh(ctx), adapter, create())).exitCode, 5);
  const changed = create();
  changed.item.data.email = 'other@sample.rikkeijobs.test';
  assert.equal((await apply(ctx, adapter, changed)).exitCode, 5);
  await saveDataset(pool, { ...dataset, version: 'v2' });
  assert.equal((await apply({ ...ctx, version: 'v2' }, adapter, create())).exitCode, 5);
  assert.equal((await apply(ctx, adapter, create())).exitCode, 5);
  await saveDataset(pool, dataset);
  assert.equal(keys.length, 1);
  assert.equal((await apply(retry(ctx), adapter, create())).exitCode, 0);
  assert.equal(keys.length, 2);
  assert.equal(keys[1], keys[0]);
}));

const sql = {
  async apply({ client, ids }, { action, item: { data, dependsOn }, entry }) {
    const id = entry?.realId ?? data.id;
    if (action === 'delete') {
      await client.query('DELETE FROM contacts WHERE id=$1', [id]);
      return entry;
    }
    if (action === 'update') {
      await client.query('UPDATE contacts SET email=$2 WHERE id=$1', [id, data.email]);
    } else {
      await client.query('INSERT INTO contacts(id, email, parent) VALUES ($1,$2,$3)',
        [id, data.email, ids.get(dependsOn[0])]);
    }
    return { realId: id, fingerprint: 'fp-' + id };
  },
};
const contacts = 'CREATE TABLE contacts(id text PRIMARY KEY, email text, parent text REFERENCES contacts)';

test('interrupting either side of COMMIT preserves atomic receipts, dependencies and batch boundaries', () => fixture(async (ctx, pool) => {
  await pool.query(contacts);
  const ops = Array.from({ length: 51 }, (_, i) => create(String(i + 1), i ? ['demo/contact/1'] : []));
  const interrupt = after => ({
    ...retry(ctx),
    client: {
      getTransactionStatus: () => ctx.client.getTransactionStatus(),
      async query(text, args) {
        const commit = text === 'COMMIT';
        if (commit && !after) throw new Error('interrupted');
        const result = await ctx.client.query(text, args);
        if (commit && after) throw new Error('reply lost');
        return result;
      },
    },
  });
  for (const [after, count] of [[false, 0], [true, 50]]) {
    const stopped = interrupt(after);
    assert.equal((await apply(stopped, sql, ...ops)).exitCode, 5);
    assert.equal(stopped.ids.size, 0);
    assert.equal((await listEntries(pool, ctx)).length, count);
    assert.equal((await pool.query('SELECT * FROM contacts')).rowCount, count);
    assert.equal((await pool.query('SELECT * FROM sample_data.operations')).rowCount, count);
  }
  const resumed = retry(ctx);
  const result = await apply(resumed, sql, ...ops);
  assert.equal(result.exitCode, 0);
  assert.equal(result.counts.created, 1);
  assert.equal(resumed.ids.size, 51);
  assert.equal((await pool.query("SELECT * FROM contacts WHERE parent='1'")).rowCount, 50);
  assert.equal((await listEntries(pool, ctx)).length, 51);
}));

test('a new clean, seed and reset get new operation keys in the same generation', () => fixture(async (ctx, pool) => {
  await pool.query(contacts);
  const remove = async () => {
    const [entry] = await listEntries(pool, ctx);
    return { action: 'delete', item: entry, entry };
  };
  assert.equal((await apply(ctx, sql, create())).exitCode, 0);
  assert.equal((await apply(fresh(ctx), sql, await remove())).counts.deleted, 1);
  assert.equal((await apply(fresh(ctx), sql, create())).counts.created, 1);
  const reset = fresh(ctx);
  const operations = [await remove(), create()];
  assert.equal((await apply(reset, sql, ...operations)).exitCode, 0);
  assert.equal((await apply(retry(reset), sql, ...operations)).counts.created, 0);
  assert.equal((await pool.query('SELECT * FROM contacts')).rowCount, 1);
  assert.equal((await pool.query('SELECT DISTINCT operation_key FROM sample_data.operations')).rowCount, 5);
}));

test('a caller-owned transaction retains its locks and cannot dispatch undurable external writes', () => fixture(async (ctx, pool) => {
  await pool.query(contacts);
  await ctx.client.query('BEGIN');
  try {
    const result = await apply(ctx, sql, create());
    assert.equal(result.exitCode, 0);
    assert.equal((await pool.query('SELECT * FROM contacts')).rowCount, 0);
    let called = false;
    const api = { external: true, async apply() { called = true; return receipt; }, async inspect() { return absent; } };
    assert.equal((await apply(fresh(ctx), api, create('2'))).exitCode, 5);
    assert.equal(called, false);
  } finally {
    await ctx.client.query('ROLLBACK');
  }
  assert.deepEqual(await listEntries(pool, ctx), []);
  assert.equal((await pool.query('SELECT * FROM contacts')).rowCount, 0);
}));

test('external batches respect the request limit, wait for dependents and drain failures', () => fixture(async ctx => {
  let active = 0, peak = 0;
  const started = [];
  const api = {
    external: true,
    async apply({ ids }, { item }) {
      const id = item.data.id;
      started.push([id, ids.get(item.dependsOn[0])]);
      peak = Math.max(peak, ++active);
      await new Promise(resolve => setTimeout(resolve, id === '3' ? 0 : 20));
      active--;
      if (id === '3') throw new Error();
      return { realId: id, fingerprint: id };
    },
    async inspect() { return absent; },
  };
  const ops = [create(), create('2', ['demo/contact/1']), create('3'), create('4', ['demo/contact/3'])];
  assert.equal((await apply(ctx, api, ...ops)).exitCode, 5);
  assert.equal(active, 0);
  assert.ok(peak > 0 && peak <= 2);
  assert.deepEqual(started, [['1', undefined], ['2', '1'], ['3', undefined]]);
  assert.deepEqual((await listEntries(ctx.client, ctx)).map(e => e.realId), ['1', '2']);
}));

const bytes = Buffer.from('synthetic file');
const file = { realId: '1', file: 'sample.pdf', fingerprint: createHash('sha256').update(bytes).digest('hex') };
function fileAdapter(publish, result = file) {
  return {
    external: true, apply: publish,
    async inspect(ctx) { return inspectPublication(ctx, result); },
  };
}

test('file publication survives interruption before and after atomic rename and never overwrites a collision', async t => {
  const root = await fs.mkdtemp(join(tmpdir(), 'sample-recovery-'));
  t.after(() => fs.rm(root, { force: true, recursive: true }));
  await fixture(async ctx => {
    ctx.files = { root };
    const path = join(root, file.file);
    let phase = 'before', publishes = 0;
    const api = fileAdapter(async scoped => {
      if (phase === 'before') throw new Error();
      publishes++;
      await publishFile(scoped, file, bytes);
      throw new Error('ack lost');
    });
    assert.equal((await apply(ctx, api, create())).exitCode, 5);
    assert.deepEqual(await fs.readdir(root), []);
    phase = 'after';
    assert.equal((await apply(retry(ctx), api, create())).exitCode, 5);
    assert.deepEqual(await fs.readFile(path), bytes);
    assert.equal((await apply(retry(ctx), api, create())).exitCode, 0);
    assert.equal(publishes, 1);
    assert.deepEqual(await fs.readdir(root), ['sample.pdf']);
    assert.equal((await listEntries(ctx.client, ctx))[0].file, file.file);

    const another = fresh(ctx);
    const collision = { ...file, realId: '2', file: 'team.pdf' };
    const teamPath = join(root, collision.file);
    await fs.writeFile(teamPath, bytes);
    const teamFile = await fs.stat(teamPath, { bigint: true });
    const team = fileAdapter(scoped => publishFile(scoped, collision, bytes), collision);
    assert.equal((await apply(another, team, create('2'))).exitCode, 5);
    assert.equal((await apply(another, team, create('2'))).exitCode, 5);
    assert.equal((await listEntries(ctx.client, ctx)).length, 1);
    assert.equal((await fs.stat(teamPath, { bigint: true })).ino, teamFile.ino);
    assert.deepEqual(await fs.readFile(teamPath), bytes);
  });
});

test('a wrong file checksum blocks publication and leaves the registry empty', async t => {
  const root = await fs.mkdtemp(join(tmpdir(), 'sample-recovery-'));
  t.after(() => fs.rm(root, { force: true, recursive: true }));
  await fixture(async ctx => {
    ctx.files = { root };
    const bad = fileAdapter(scoped => publishFile(scoped, file, Buffer.from('corrupt')));
    assert.equal((await apply(ctx, bad, create())).exitCode, 5);
    assert.deepEqual(await fs.readdir(root), []);
    assert.deepEqual(await listEntries(ctx.client, ctx), []);
  });
});

test('a partial SQL attempt cannot continue under a new version or cross a scope', () => fixture(async (ctx, pool) => {
  await pool.query(contacts);
  assert.equal((await apply(ctx, sql, create())).exitCode, 0);
  await saveDataset(pool, { ...dataset, version: 'v2' });
  const next = { ...ctx, version: 'v2' };
  assert.equal((await apply(next, sql, create('2'))).exitCode, 5);
  const [entry] = await listEntries(pool, ctx);
  const changed = { ...entry, scopeId: 'other' };
  assert.equal((await apply(fresh(next), sql, { action: 'delete', item: changed, entry: changed })).exitCode, 5);
  const updated = item('1');
  updated.data.email = 'updated@sample.rikkeijobs.test';
  const update = { action: 'update', item: updated, entry };
  assert.equal((await apply(fresh(next), sql, update)).counts.updated, 1);
  const stale = { ...update, item: item('1') };
  assert.equal((await apply(fresh(next), sql, stale)).exitCode, 5);
  assert.deepEqual((await pool.query('SELECT email FROM contacts')).rows, [{ email: updated.data.email }]);
}));

test('lost update and delete responses need operation-specific evidence, including a tombstone', () => fixture(async (ctx, pool) => {
  const api = { external: true, async apply() { return receipt; }, async inspect() { return absent; } };
  assert.equal((await apply(ctx, api, create())).exitCode, 0);
  for (const action of ['update', 'delete']) {
    const [entry] = await listEntries(pool, ctx);
    const op = { action, entry, item: action === 'delete' ? entry : item('1') };
    const next = fresh(ctx);
    let calls = 0, proof;
    const row = item('1').data;
    const seen = action === 'delete'
      ? { ...absent, absent: false }
      : { byId: row, byNaturalKey: row, fingerprint: 'new', references: [] };
    const adapter = {
      external: true,
      async apply({ operationKey }) {
        calls++;
        proof = { operationKey, realId: '1', fingerprint: 'new' };
        throw new Error('lost');
      },
      async inspect() { return seen; },
    };
    assert.equal((await apply(next, adapter, op)).exitCode, 5);
    assert.equal((await apply(next, adapter, op)).exitCode, 5);
    assert.deepEqual(await listEntries(pool, ctx), [entry]);
    seen.proof = proof;
    assert.equal((await apply(next, adapter, op)).exitCode, 0);
    assert.equal(calls, 1);
    if (action === 'update') assert.equal((await listEntries(pool, ctx))[0].fingerprint, 'new');
  }
  assert.deepEqual(await listEntries(pool, ctx), []);
}));

test('a lost acknowledgement of the receipt commit cleans the file witness on replay', async t => {
  const root = await fs.mkdtemp(join(tmpdir(), 'sample-commit-'));
  t.after(() => fs.rm(root, { force: true, recursive: true }));
  await fixture(async ctx => {
    ctx.files = { root };
    const lost = {
      ...ctx,
      client: {
        getTransactionStatus: () => ctx.client.getTransactionStatus(),
        async query(text, args) {
          const result = await ctx.client.query(text, args);
          if (text === 'COMMIT') throw new Error('reply lost');
          return result;
        },
      },
    };
    const uploader = fileAdapter(scoped => publishFile(scoped, file, bytes));
    assert.equal((await apply(lost, uploader, create())).exitCode, 5);
    assert.equal((await listEntries(ctx.client, ctx)).length, 1);
    const pending = await pendingOperations(ctx);
    assert.equal(pending.length, 1);
    assert.equal(pending[0].attemptId, ctx.attemptId);
    assert.equal((await apply(retry(ctx), uploader, create())).exitCode, 0);
    assert.deepEqual(await pendingOperations(ctx), []);
    assert.deepEqual(await fs.readdir(root), ['sample.pdf']);
  });
});

test('interruption on either side of staging rename can reuse verified bytes without a partial public file', async t => {
  const root = await fs.mkdtemp(join(tmpdir(), 'sample-stage-'));
  t.after(() => fs.rm(root, { force: true, recursive: true }));
  await fixture(async ctx => {
    ctx.files = { root };
    const rename = fs.rename;
    const uploader = fileAdapter(scoped => publishFile(scoped, file, bytes));
    for (const after of [false, true]) {
      const stop = t.mock.method(fs, 'rename', async (...args) => {
        if (after) await rename(...args);
        throw new Error('interrupted');
      });
      assert.equal((await apply(ctx, uploader, create())).exitCode, 5);
      assert.equal((await fs.readdir(root)).includes(file.file), false);
      stop.mock.restore();
    }
    assert.equal((await apply(retry(ctx), uploader, create())).exitCode, 0);
    assert.deepEqual(await fs.readdir(root), ['sample.pdf']);
    assert.deepEqual(await fs.readFile(join(root, file.file)), bytes);
  });
});

test('rebuilt reset preserves committed creates from an initially empty registry', () => fixture(async (ctx, pool) => {
  await pool.query(contacts);
  const req = { env: 'demo', scope: 'shared', action: 'reset', group: 'all', size: 'compact', dryRun: false };
  const items = Array.from({ length: 51 }, (_, index) => item(String(index + 1).padStart(2, '0')));
  async function rebuild() {
    const entries = await listEntries(pool, ctx);
    const rows = (await pool.query('SELECT * FROM contacts')).rows;
    const seen = new Map(items.map(target => {
      const row = rows.find(r => r.id === target.data.id);
      return [target.key, row ? {
        byId: row, byNaturalKey: row, fingerprint: 'fp-' + row.id, references: [],
      } : absent];
    }));
    return buildPlan(req, { ...dataset, items }, entries, seen);
  }
  const interrupted = {
    async apply(scoped, op) {
      if (op.item.data.id === '51') throw new Error('interrupted in second batch');
      return sql.apply(scoped, op);
    },
  };
  assert.deepEqual(await listEntries(pool, ctx), []);
  assert.equal((await applyPlan(ctx, await rebuild(), adapters(interrupted))).exitCode, 5);
  assert.equal((await listEntries(pool, ctx)).length, 50);
  const rebuilt = await rebuild();
  assert.equal(rebuilt.orderedOps.filter(op => op.action === 'delete').length, 50);
  const resumed = retry(ctx);
  const result = await applyPlan(resumed, rebuilt, adapters(sql));
  assert.equal(result.exitCode, 0);
  assert.equal(result.counts.deleted, 0);
  assert.equal(result.counts.created, 1);
  assert.equal(resumed.ids.size, 51);
  assert.equal((await listEntries(pool, ctx)).length, 51);
  assert.equal((await pool.query('SELECT * FROM contacts')).rowCount, 51);
}));

for (const change of ['missing', 'replaced']) {
  test('file cleanup rejects a ' + change + ' target after witness unlink', async t => {
    const root = await fs.mkdtemp(join(tmpdir(), 'sample-cleanup-'));
    t.after(() => fs.rm(root, { force: true, recursive: true }));
    await fixture(async ctx => {
      ctx.files = { root };
      const uploader = fileAdapter(scoped => publishFile(scoped, file, bytes));
      const unlink = fs.unlink;
      const stop = t.mock.method(fs, 'unlink', async path => {
        await unlink(path);
        throw new Error('interrupted after unlink');
      });
      assert.equal((await apply(ctx, uploader, create())).exitCode, 5);
      stop.mock.restore();
      assert.deepEqual(await fs.readdir(root), [file.file]);
      assert.equal((await pendingOperations(ctx))[0].state, 'CLEANUP');
      const target = join(root, file.file);
      const original = join(root, 'original');
      await fs.rename(target, original);
      if (change === 'replaced') await fs.writeFile(target, bytes);
      assert.equal((await apply(retry(ctx), uploader, create())).exitCode, 5);
      assert.equal((await pendingOperations(ctx)).length, 1);
      if (change === 'replaced') {
        assert.deepEqual(await fs.readFile(target), bytes);
        await fs.unlink(target);
      } else {
        await assert.rejects(fs.stat(target), { code: 'ENOENT' });
      }
      await fs.rename(original, target);
      assert.equal((await apply(retry(ctx), uploader, create())).exitCode, 0);
      assert.deepEqual(await pendingOperations(ctx), []);
    });
  });
}

test('file updates pin the post-rename birth time and reject a replaced target', async t => {
  const root = await fs.mkdtemp(join(tmpdir(), 'sample-tunnel-'));
  t.after(() => fs.rm(root, { recursive: true, force: true }));
  const target = join(root, file.file);
  const ctx = { ...dataset, files: { root }, operationKey: 'a'.repeat(64), client: { query: async () => {} } };
  const rename = fs.rename;
  const lstat = fs.lstat;
  let published = false;
  // NTFS may restore the birth time of a recently removed name on rename.
  t.mock.method(fs, 'rename', async (from, to) => {
    await rename(from, to);
    if (to === target) published = true;
  });
  t.mock.method(fs, 'lstat', async (...args) => {
    const info = await lstat(...args);
    if (published && info.isFile()) info.birthtimeNs += 1000000n;
    return info;
  });
  await fs.writeFile(target, bytes);
  const receipt = await publishFile(ctx, file, bytes, file.fingerprint);
  await clearPublication(ctx, receipt);
  assert.deepEqual(await fs.readdir(root), [file.file]);

  // Same bytes in a different file must never acquire a receipt.
  published = false;
  t.mock.method(fs, 'rename', async (from, to) => {
    await rename(from, to);
    if (to === target) {
      await fs.unlink(target);
      await fs.writeFile(target, bytes);
    }
  });
  await assert.rejects(publishFile(ctx, file, bytes, file.fingerprint), /AMBIGUOUS/);
});
