import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import fs from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { execute } from '../../src/engine/execute.mjs';
import { fingerprint, observeRows } from '../../src/engine/plan.mjs';
import { compatibleTarget, withDb } from './db.mjs';

export const request = (action, dryRun = false) =>
  ({ env: 'demo', scope: 'shared', group: 'all', size: 'compact', action, dryRun });

const empty = async () => [];
const rule = { table: null, sources: [], campus: empty, files: empty, runs: empty, crossDomain: empty };

function contact(events) {
  return {
    rule: {
      ...rule,
      table: { schema: 'public', name: 'contacts', id: 'id' },
      sources: [{ schema: 'public', name: 'audit' }],
      crossDomain: async (client, entry) =>
        (await client.query("SELECT 'audit' AS relation FROM audit WHERE actor=$1", [entry.realId])).rows,
    },
    async inspect({ client, entries }, item) {
      const entry = entries.get(item.key);
      const { rows } = await client.query('SELECT * FROM contacts WHERE id=$1', [entry?.realId ?? item.data.id]);
      const seen = observeRows(item, entry, rows, []);
      return { ...seen, scheduledAt: seen.byId?.id === '1' ? '2026-12-01T12:00:00+07:00' : undefined };
    },
    async apply({ client, ids }, { action, item, entry }) {
      events.push(action);
      const { id, name } = item.data;
      const parent = ids.get(item.dependsOn[0]);
      if (item.dependsOn.length) assert.ok(parent);
      if (entry) {
        const { rows: [row] } = await client.query('SELECT * FROM contacts WHERE id=$1 FOR UPDATE', [entry.realId]);
        assert.equal(fingerprint(row), entry.fingerprint);
      }
      if (action === 'delete') {
        await client.query('DELETE FROM contacts WHERE id=$1', [entry.realId]);
        return entry;
      }
      const { rows: [row] } = action === 'create'
        ? await client.query('INSERT INTO contacts VALUES ($1,$2) RETURNING *', [id, name])
        : await client.query('UPDATE contacts SET name=$2 WHERE id=$1 RETURNING *', [id, name]);
      return { realId: row.id, fingerprint: fingerprint(row) };
    },
    async verify({ client }, entry) {
      const { rows: [row] } = await client.query('SELECT * FROM contacts WHERE id=$1', [entry.realId]);
      return row && fingerprint(row) === entry.fingerprint ? [] : [{ code: 'CONTACT_MISMATCH' }];
    },
  };
}

function external(events, remote) {
  return {
    rule, external: true,
    async inspect({ operationKey }) {
      const row = remote.row;
      const seen = { byId: row, byNaturalKey: row, fingerprint: row && fingerprint(row), references: [] };
      if (operationKey && !remote.hideProof) seen.proof = remote.proof;
      return seen;
    },
    async apply({ client, operationKey }, { action, item, entry }) {
      assert.equal(client.getTransactionStatus(), 'I');
      const { rows } = await client.query('SELECT state FROM sample_data.operations WHERE operation_key=$1',
        [operationKey]);
      assert.equal(rows[0].state, 'PENDING');
      events.push('remote-' + action);
      remote.row = action === 'delete' ? null : item.data;
      const receipt = remote.row ? { realId: remote.row.id, fingerprint: fingerprint(remote.row) } : entry;
      remote.proof = { ...receipt, operationKey };
      if (action === 'create' && remote.loseReply) {
        remote.loseReply = false;
        throw new Error('lost reply');
      }
      return receipt;
    },
    async verify(_, entry) {
      return remote.row && fingerprint(remote.row) === entry.fingerprint ? [] : [{ code: 'REMOTE_MISMATCH' }];
    },
  };
}

async function backupSources(t, container, events) {
  const dir = await fs.mkdtemp(join(tmpdir(), 'sample-lifecycle-'));
  t.after(() => fs.rm(dir, { recursive: true, force: true }));
  const volumes = {};
  for (const name of ['profile_files', 'company_uploads', 'recruitment_cvs', 'mock']) {
    volumes[name] = join(dir, name);
    await fs.mkdir(volumes[name]);
  }
  const root = join(dir, 'backups');
  await fs.mkdir(root);
  const env = { PGUSER: container.getUsername(), PGDATABASE: container.getDatabase() };
  const script = await fs.readFile(new URL('../../scripts/snapshot.sh', import.meta.url), 'utf8');
  await container.copyContentToContainer([{ content: script.replaceAll('\r\n', '\n'), target: '/tmp/snapshot.sh' }]);
  return {
    volumes, root, snapshotCampus: async () => Buffer.from('{"catalog":{},"rows":[]}'),
    async postgres(mode, file) {
      events.push(mode);
      const path = '/tmp/' + randomUUID();
      if (mode === 'check') await container.copyContentToContainer([{ content: await fs.readFile(file), target: path }]);
      assert.equal((await container.exec(['sh', '/tmp/snapshot.sh', mode, path], { env })).exitCode, 0);
      if (mode === 'dump') {
        const { stdout } = await container.exec(['base64', path]);
        await fs.writeFile(file, Buffer.from(stdout, 'base64'), { flag: 'wx' });
      }
    },
  };
}

export function fixture(t, fn) {
  return withDb(async (pool, container) => {
    await pool.query(`
      CREATE TABLE contacts (id text PRIMARY KEY, name text NOT NULL);
      CREATE TABLE team_links (id text PRIMARY KEY, person text REFERENCES contacts ON DELETE CASCADE);
      CREATE TABLE audit (actor text NOT NULL);
      INSERT INTO contacts VALUES ('team','protected')`);
    const events = [];
    const remote = { row: null };
    const adapters = new Map([['contact', contact(events)], ['remote', external(events, remote)]]);
    const freeze = name => async () => {
      events.push(name);
      return async () => { events.push('-' + name); };
    };
    const ctx = {
      version: 'v1', seed: 'fixture', target: await compatibleTarget(pool),
      backup: await backupSources(t, container, events), today: () => '2029-03-01',
      freezeCampus: freeze('campus'), freezeFiles: freeze('files'),
      async withLock(scope, work) {
        events.push('lock');
        try {
          return await work();
        } finally {
          events.push('unlock');
        }
      },
      buildManifest(req, options) {
        const { version, seed, anchor } = options;
        const person = (id, dependsOn) => ({
          key: 'demo/contact/000' + id, kind: 'contact', group: 'demo', dependsOn,
          data: { id, name: version + '-' + id },
        });
        const first = person('1', []);
        const items = [first];
        if (ctx.mixed) items.push({
          key: 'demo/remote/0001', kind: 'remote', group: 'demo',
          data: { id: '3' }, dependsOn: [first.key],
        });
        items.push(person('2', [items.at(-1).key]));
        return { version, seed, anchor, size: req.size, items };
      },
    };
    const run = (action, dryRun, details) => execute(ctx, { ...request(action, dryRun), ...details }, adapters);
    await fn({ pool, ctx, run, events, adapters, remote });
  });
}
