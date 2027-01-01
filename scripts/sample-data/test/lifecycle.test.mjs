import assert from 'node:assert/strict';
import test from 'node:test';
import { main } from '../src/cli.mjs';
import { execute } from '../src/engine/execute.mjs';
import { listEntries, readDataset } from '../src/store/registry.mjs';
import { fixture, request } from './support/fixture-adapter.mjs';

const shared = { env: 'demo', scopeId: 'shared', generation: 1 };

test('lateReference: a team link after preview prevents even the first delete and backup', t =>
  fixture(t, async ({ pool, run, ctx, events }) => {
    assert.equal((await run('seed')).exitCode, 0);
    const preview = await run('clean', true);
    assert.equal(preview.counts.deleted, 2);
    ctx.approvedDigest = preview.digest;
    // The first row in deletion order is untouched even when the second row is now referenced.
    const freeze = ctx.freezeFiles;
    ctx.freezeFiles = async scope => {
      await pool.query("INSERT INTO team_links VALUES ('team', '1')");
      return freeze(scope);
    };
    events.length = 0;
    const report = await run('clean');
    const removed = events.filter(action => action === 'delete').length;
    assert.equal(report.exitCode, 3);
    assert.ok(report.conflicts.some(finding => finding.code === 'REFERENCED'));
    assert.equal(removed, 0);
    assert.deepEqual(events, ['lock', 'campus', 'files', '-files', '-campus', 'unlock']);
    assert.equal((await pool.query('SELECT * FROM team_links')).rowCount, 1);
    assert.equal((await listEntries(pool, shared)).length, 2);
  }));

test('read-only previews, status and verify never install a schema, log in or send events', t =>
  fixture(t, async ({ pool, run, ctx, events, adapters }) => {
    const inspect = adapters.get('contact').inspect;
    adapters.get('contact').inspect = async (context, item) => {
      assert.equal((await context.client.query('SHOW transaction_read_only')).rows[0].transaction_read_only, 'on');
      return inspect(context, item);
    };
    assert.equal((await run('status')).counts.actual, 0);
    const verify = await run('verify');
    assert.equal(verify.exitCode, 5);
    assert.equal(verify.counts.expected, 2);
    assert.equal((await run('seed', true)).counts.created, 2);
    assert.deepEqual(events, []);
    ctx.target.allowWrites = false;
    assert.equal((await run('seed')).exitCode, 4);
    const status = await run('status');
    assert.equal(status.exitCode, 4);
    assert.equal(status.counts.expected, 2);
    assert.ok(status.conflicts.some(f => f.code === 'WRITES_DISABLED'));
    assert.equal((await pool.query("SELECT to_regnamespace('sample_data') AS schema")).rows[0].schema, null);
  }));

test('seed twice, update, reset and clean keep dry-run counts, immutable anchor and team data', t =>
  fixture(t, async ({ pool, run, ctx, events }) => {
    async function compare(action, details = {}) {
      const preview = await run(action, true, details);
      assert.equal(preview.exitCode, 0);
      assert.match(preview.digest, /^[a-f0-9]{64}$/);
      ctx.approvedDigest = preview.digest;
      const report = await run(action, false, details);
      delete ctx.approvedDigest;
      assert.equal(report.exitCode, 0, JSON.stringify(report));
      assert.deepEqual(report.counts, preview.counts);
      return report;
    }
    const seed = await compare('seed', { anchor: '2028-02-29' });
    assert.equal(seed.counts.created, 2);
    assert.equal(seed.counts.byKind.contact.actual, 2);
    const second = await compare('seed', { anchor: '2029-03-01' });
    assert.equal(second.counts.created, 0);
    assert.equal(second.counts.preserved, 2);
    assert.equal((await readDataset(pool, shared)).anchor, '2028-02-29');
    const status = await run('status');
    assert.equal(status.counts.actual, 2);
    assert.ok(status.bytes > 0);
    assert.ok(status.warnings.some(f => f.code === 'SCHEDULE_EXPIRED'));
    assert.equal((await run('verify')).exitCode, 0);
    ctx.version = 'v2';
    assert.equal((await compare('update')).counts.updated, 2);
    const reset = await compare('reset', { anchor: '2030-01-01' });
    assert.equal(reset.counts.deleted, 2);
    assert.equal(reset.counts.created, 2);
    assert.equal((await readDataset(pool, shared)).anchor, '2030-01-01');
    assert.equal((await compare('clean')).counts.deleted, 2);
    assert.equal((await listEntries(pool, shared)).length, 0);
    assert.deepEqual((await pool.query('SELECT id FROM contacts')).rows, [{ id: 'team' }]);
    assert.equal(events.filter(action => action === 'dump').length, 3);
  }));

test('missing adapters or barriers, a bad digest, backup failure and team edits fail closed', t =>
  fixture(t, async ({ pool, run, ctx, events, adapters }) => {
    assert.equal((await execute(ctx, request('seed'), new Map())).exitCode, 4);
    const { freezeFiles } = ctx;
    ctx.freezeFiles = undefined;
    assert.equal((await run('seed')).exitCode, 4);
    ctx.freezeFiles = freezeFiles;
    ctx.approvedDigest = 'a'.repeat(64);
    assert.equal((await run('seed')).exitCode, 3);
    delete ctx.approvedDigest;
    assert.equal((await pool.query("SELECT to_regnamespace('sample_data') AS schema")).rows[0].schema, null);
    assert.equal((await run('seed')).exitCode, 0);
    events.length = 0;
    const { postgres } = ctx.backup;
    ctx.backup.postgres = async () => { throw new Error('private'); };
    const failed = await run('reset');
    assert.equal(failed.exitCode, 4);
    assert.doesNotMatch(JSON.stringify(failed), /private/);
    assert.deepEqual(events.slice(-3), ['-files', '-campus', 'unlock']);
    assert.equal((await readDataset(pool, shared)).state, 'READY');
    ctx.backup.postgres = postgres;
    await pool.query("UPDATE contacts SET name='touched' WHERE id='1'");
    for (const action of ['update', 'reset', 'clean']) {
      assert.equal((await run(action)).exitCode, 3);
    }
    assert.equal(events.includes('delete'), false);
    assert.equal((await pool.query("SELECT name FROM contacts WHERE id='1'")).rows[0].name, 'touched');
    const actor = { subject: 'operator', permissions: ['read'], environments: ['demo'] };
    const log = t.mock.method(console, 'log', () => {});
    await main(['seed', '--env=demo', '--size=compact'], { ...actor, permissions: ['write:shared'] },
      req => execute(ctx, req, adapters));
    const report = JSON.parse(log.mock.calls[0].arguments[0]);
    assert.match(report.digest, /^[a-f0-9]{64}$/);
    assert.deepEqual(report.warnings, [{ code: 'SCHEDULE_EXPIRED', key: 'demo/contact/0001' }]);
  }));

test('a busy source blocks writes, pg_dump reads while FK and cross-domain writers are blocked', t =>
  fixture(t, async ({ pool, run, ctx, events }) => {
    assert.equal((await run('seed')).exitCode, 0);
    const client = await pool.connect();
    try {
      await client.query("BEGIN; LOCK TABLE audit IN ROW EXCLUSIVE MODE");
      ctx.lockTimeoutMs = 100;
      const busy = await run('clean');
      assert.equal(busy.exitCode, 4);
      assert.equal(events.includes('dump'), false);
      await client.query("ROLLBACK; SET lock_timeout='100ms'");
      const postgres = ctx.backup.postgres;
      let checked = false;
      ctx.backup.postgres = async (mode, file) => {
        if (mode === 'dump') {
          assert.equal((await client.query('SELECT * FROM contacts')).rowCount, 3);
          for (const statement of [
            "INSERT INTO team_links VALUES ('x','1')",
            "INSERT INTO audit VALUES ('1')",
            "UPDATE contacts SET name='changed' WHERE id='1'",
          ]) await assert.rejects(client.query(statement), { code: '55P03' });
          checked = true;
        }
        return postgres(mode, file);
      };
      assert.equal((await run('clean')).exitCode, 0);
      assert.equal(checked, true);
      assert.equal((await client.query("INSERT INTO audit VALUES ('1')")).rowCount, 1);
    } finally {
      await client.query('ROLLBACK');
      client.release();
    }
  }));

test('a failed verification rolls SQL and registry back, marks incomplete and retries only the pinned attempt', t =>
  fixture(t, async ({ pool, run, ctx, adapters }) => {
    const adapter = adapters.get('contact');
    const check = adapter.verify;
    adapter.verify = async () => [{ code: 'FAILED_CHECK' }];
    const failed = await run('seed');
    assert.equal(failed.exitCode, 5);
    assert.equal(failed.counts.created, 0);
    assert.equal((await readDataset(pool, shared)).state, 'RECOVERY_REQUIRED');
    assert.deepEqual(await listEntries(pool, shared), []);
    assert.equal((await pool.query('SELECT * FROM contacts')).rowCount, 1);
    assert.equal((await run('status')).exitCode, 5);
    adapter.verify = check;
    const before = (await pool.query('SELECT attempt_id FROM sample_data.attempts')).rows;
    assert.equal(before.length, 1);
    ctx.version = 'v2';
    assert.equal((await run('seed')).exitCode, 5);
    ctx.version = 'v1';
    assert.equal((await run('clean')).exitCode, 5);
    assert.equal((await run('seed')).exitCode, 0);
    assert.equal((await readDataset(pool, shared)).state, 'READY');
    assert.deepEqual((await pool.query('SELECT attempt_id FROM sample_data.attempts WHERE finished')).rows, before);
  }));

test('mixed SQL and external reset recovers a lost reply without repeating committed deletes or creates', t =>
  fixture(t, async ({ pool, run, ctx, adapters, events, remote }) => {
    ctx.mixed = true;
    assert.equal((await run('seed')).exitCode, 0);
    events.length = 0;
    remote.loseReply = true;
    const failure = await run('reset');
    assert.equal(failure.exitCode, 5);
    assert.equal(failure.counts.actual, 1);
    assert.equal(failure.counts.deleted, 3);
    assert.equal(failure.counts.created, 1);
    const attempts = () => pool.query('SELECT attempt_id FROM sample_data.attempts ORDER BY attempt_id');
    const before = (await attempts()).rows;
    assert.equal(before.length, 2);
    assert.equal((await readDataset(pool, shared)).state, 'RECOVERY_REQUIRED');
    assert.equal((await run('seed')).exitCode, 5);
    remote.hideProof = true;
    assert.equal((await run('reset')).exitCode, 5);
    remote.hideProof = false;
    ctx.approvedDigest = 'a'.repeat(64);
    assert.equal((await run('reset')).exitCode, 3);
    assert.equal((await pool.query("SELECT * FROM sample_data.operations WHERE state='RECOVERY_REQUIRED'")).rowCount, 1);
    delete ctx.approvedDigest;
    const retry = await run('reset');
    assert.equal(retry.exitCode, 0, JSON.stringify(retry));
    assert.equal(retry.counts.created, 1);
    assert.equal(retry.counts.deleted, 0);
    assert.equal(retry.counts.actual, 3);
    assert.deepEqual((await attempts()).rows, before);
    for (const action of ['create', 'delete']) {
      assert.equal(events.filter(event => event === action).length, 2);
      assert.equal(events.filter(event => event === 'remote-' + action).length, 1);
    }
    assert.equal((await listEntries(pool, shared)).length, 3);
    assert.equal((await run('verify')).exitCode, 0);
    adapters.get('remote').writesSql = true;
    assert.equal((await run('clean')).exitCode, 4);
  }));

test('run context must match the trusted run ID and generation before opening the target', async () => {
  let connections = 0;
  const ctx = { target: { pool: { connect() { connections++; } } } };
  const req = { ...request('status'), scope: 'run', runId: '9056a6d0-8067-466a-a98b-aec9092a08b5' };
  assert.equal((await execute(ctx, req, new Map())).exitCode, 2);
  ctx.run = { runId: 'ee33db6a-c4d1-42ce-85b9-98bc9ed60302', generation: 1 };
  assert.equal((await execute(ctx, req, new Map())).exitCode, 2);
  assert.equal((await execute(ctx, request('status'), new Map())).exitCode, 2);
  assert.equal(connections, 0);
});

test('external SQL handover requires a live service barrier and rejects a new link before the next stage', t =>
  fixture(t, async ({ pool, run, ctx, adapters, events }) => {
    ctx.mixed = true;
    const api = adapters.get('remote');
    api.writesSql = true;
    assert.equal((await run('seed')).exitCode, 4);
    assert.equal(events.includes('create'), false);
    let frozen = false;
    ctx.freezeWriters = async () => {
      frozen = true;
      return async () => { frozen = false; };
    };
    const apply = api.apply;
    api.apply = async (context, op) => {
      assert.equal(frozen, true);
      const client = await pool.connect();
      try {
        await client.query("SET lock_timeout='200ms'");
        await client.query("INSERT INTO team_links VALUES ('unexpected', '1')");
      } finally {
        client.release();
      }
      return apply(context, op);
    };
    const report = await run('seed');
    assert.equal(report.exitCode, 5);
    assert.ok(report.conflicts.some(f => f.code === 'REFERENCED'));
    assert.equal(frozen, false);
    assert.equal(events.filter(event => event === 'create').length, 1);
    assert.equal((await pool.query('SELECT * FROM team_links')).rowCount, 1);
    assert.deepEqual(events.slice(-3), ['-files', '-campus', 'unlock']);
  }));

test('rollback before a SQL stage commits a receipt with a mismatched fingerprint', t =>
  fixture(t, async ({ pool, run, ctx, adapters, events }) => {
    ctx.mixed = true;
    const adapter = adapters.get('contact');
    const apply = adapter.apply;
    adapter.apply = async (...args) => ({ ...await apply(...args), fingerprint: 'wrong' });
    adapter.verify = async () => [];
    const report = await run('seed');
    assert.equal(report.exitCode, 5);
    assert.deepEqual(await listEntries(pool, shared), []);
    assert.equal((await pool.query('SELECT * FROM contacts')).rowCount, 1);
    assert.equal(events.includes('remote-create'), false);
  }));

test('a partial barrier failure releases prior freezes and touches no tables', t =>
  fixture(t, async ({ pool, run, ctx, events }) => {
    ctx.freezeFiles = async () => { throw new Error('private'); };
    assert.equal((await run('seed')).exitCode, 4);
    assert.deepEqual(events, ['lock', 'campus', '-campus', 'unlock']);
    assert.equal((await pool.query("SELECT to_regnamespace('sample_data') AS schema")).rows[0].schema, null);
  }));

test('a dependent external call waits for verification of its parent, including on resume', t =>
  fixture(t, async ({ ctx, run, adapters, events }) => {
    const parent = adapters.get('remote');
    const verify = parent.verify;
    parent.verify = async () => [{ code: 'NOT_ACTIVE' }];
    let child = null;
    adapters.set('child', {
      ...parent,
      async inspect() {
        return { byId: child, byNaturalKey: child, fingerprint: child && 'child-receipt', references: [] };
      },
      async apply() {
        events.push('child-create');
        child = { id: '2' };
        return { realId: child.id, fingerprint: 'child-receipt' };
      },
      async verify() { return []; },
    });
    ctx.buildManifest = (req, options) => ({
      ...options, size: req.size, items: [
        { key: 'demo/remote/0001', kind: 'remote', group: 'demo', data: { id: '1' }, dependsOn: [] },
        { key: 'demo/child/0001', kind: 'child', group: 'demo', data: { id: '2' }, dependsOn: ['demo/remote/0001'] },
      ],
    });
    for (let attempt = 0; attempt < 2; attempt++) {
      const report = await run('seed');
      assert.equal(report.exitCode, 5);
      assert.ok(report.conflicts.some(f => f.code === 'NOT_ACTIVE'));
      assert.equal(events.includes('child-create'), false);
    }
    parent.verify = verify;
    assert.equal((await run('seed')).exitCode, 0);
    assert.equal(events.filter(event => event === 'remote-create').length, 1);
    assert.equal(events.filter(event => event === 'child-create').length, 1);
  }));

test('journal lock timeout covers external confirmations and recovery and restores pooled settings', t =>
  fixture(t, async ({ pool, ctx, run, adapters, events }) => {
    ctx.mixed = true;
    ctx.lockTimeoutMs = 100;
    const blocker = await pool.connect();
    const both = async fn => {
      const clients = await Promise.all([pool.connect(), pool.connect()]);
      try {
        for (const client of clients) await fn(client);
      } finally {
        for (const client of clients) client.release();
      }
    };
    const timeout = async client => (await client.query('SHOW lock_timeout')).rows[0].lock_timeout;
    const previous = async client => assert.equal(await timeout(client), '2s');
    const api = adapters.get('remote');
    const { apply, inspect } = api;
    const observed = [];
    let blockedAt;
    try {
      // A finite outer limit also lets a regression fail without hanging the suite.
      await both(client => client.query("SET lock_timeout='2s'"));
      api.apply = async (context, op) => {
        const result = await apply(context, op);
        observed.push(await timeout(context.client));
        await blocker.query('BEGIN');
        await blocker.query('SELECT 1 FROM sample_data.operations WHERE operation_key=$1 FOR UPDATE',
          [context.operationKey]);
        await blocker.query('SELECT 1 FROM sample_data.datasets FOR NO KEY UPDATE');
        blockedAt = performance.now();
        return result;
      };
      const failed = await run('seed');
      assert.equal(failed.exitCode, 5);
      assert.deepEqual(events.slice(-3), ['-files', '-campus', 'unlock']);
      assert.ok(performance.now() - blockedAt < 1500, 'journal waited for the outer pool timeout');
      assert.deepEqual(observed, ['100ms']);
      await both(previous);
      await blocker.query('ROLLBACK');
      api.inspect = async context => {
        if (context.operationKey) observed.push(await timeout(context.client));
        return inspect(context);
      };
      assert.equal((await run('seed')).exitCode, 0);
      assert.deepEqual(observed, ['100ms', '100ms']);
      assert.equal(events.filter(event => event === 'remote-create').length, 1);
      await both(previous);
    } finally {
      if (blocker.getTransactionStatus() !== 'I') await blocker.query('ROLLBACK');
      blocker.release();
    }
  }));

test('a deleted external child missing from the manifest still protects its parent on retry', t =>
  fixture(t, async ({ ctx, run, pool, adapters, events, remote }) => {
    ctx.mixed = true;
    const build = ctx.buildManifest;
    ctx.buildManifest = (req, options) => {
      const manifest = build(req, options);
      manifest.items = manifest.items.slice(0, req.action === 'seed' ? 2 : 1);
      return manifest;
    };
    await pool.query('CREATE TABLE remote_audit (actor text)');
    const child = adapters.get('remote');
    child.rule = { ...child.rule, sources: [{ schema: 'public', name: 'remote_audit' }] };
    assert.equal((await run('seed')).exitCode, 0);
    const original = (await listEntries(pool, shared)).find(entry => entry.kind === 'remote');
    child.apply = async (_, op) => {
      events.push('reported-delete');
      return op.entry; // The API acknowledged deletion but the child is still present.
    };
    assert.equal((await run('clean')).exitCode, 5);
    assert.deepEqual((await listEntries(pool, shared)).map(e => e.kind), ['contact']);

    const inspect = child.inspect;
    const observations = [];
    child.inspect = async (context, item) => {
      const { rows } = await context.client.query(`
        SELECT 1 FROM pg_locks WHERE relation='remote_audit'::regclass AND pid=pg_backend_pid()
          AND mode='ShareRowExclusiveLock' AND granted`);
      observations.push({ entry: context.entries.get(item.key), locked: rows.length === 1 });
      return inspect(context, item);
    };
    assert.equal((await run('clean')).exitCode, 5);
    assert.deepEqual(observations, [{ entry: original, locked: true }]);
    assert.equal(events.includes('delete'), false);
    assert.equal((await pool.query("SELECT 1 FROM contacts WHERE id='1'")).rowCount, 1);

    remote.row = null;
    child.inspect = async (...args) => ({ ...await inspect(...args), file: 'remaining-asset.pdf' });
    assert.equal((await run('clean')).exitCode, 5);
    assert.equal(events.includes('delete'), false);
    child.inspect = inspect;
    assert.equal((await run('clean')).exitCode, 0);
    assert.equal(events.filter(event => event === 'reported-delete').length, 1);
    assert.equal(events.filter(event => event === 'delete').length, 1);
  }));

test('interrupted file updates and clean recover the original operation even after registry changes', t =>
  fixture(t, async ({ ctx, pool, adapters, run }) => {
    const { fileAdapter } = await import('../src/assets.mjs');
    const { sampleId } = await import('../src/domain/people.mjs');
    const { readFile, writeFile } = await import('node:fs/promises');
    const { join } = await import('node:path');
    ctx.files = ctx.backup.volumes;
    const key = 'demo/profileImage/0001';
    const file = join(ctx.files.profile_files, sampleId(key) + '.png');
    const build = ctx.buildManifest;
    ctx.buildManifest = (req, options) => {
      const manifest = build(req, options);
      manifest.items.push({ key, kind: 'profileImage', group: 'demo', dependsOn: [manifest.items[0].key],
        data: { id: sampleId(key) } });
      return manifest;
    };
    adapters.set('profileImage', { ...fileAdapter, async apply(context, op) {
      await fileAdapter.apply(context, op);
      throw new Error('lost reply');
    } });
    assert.equal((await run('seed')).exitCode, 5);
    adapters.set('profileImage', fileAdapter);
    const image = await readFile(file);
    await writeFile(file, 'team');
    assert.equal((await run('seed')).exitCode, 5);
    assert.equal(await readFile(file, 'utf8'), 'team');
    await writeFile(file, image);
    assert.equal((await run('seed')).exitCode, 0);
    ctx.version = 'v2';
    for (const action of ['update', 'clean']) {
      await pool.query(`CREATE OR REPLACE FUNCTION fail_cleanup() RETURNS trigger AS $$
        BEGIN RAISE EXCEPTION 'simulated interruption'; END; $$ LANGUAGE plpgsql;
        CREATE TRIGGER fail_cleanup BEFORE UPDATE ON sample_data.operations
        FOR EACH ROW WHEN (OLD.state='CLEANUP' AND NEW.state='DONE') EXECUTE FUNCTION fail_cleanup()`);
      assert.equal((await run(action)).exitCode, 5);
      await pool.query('DROP TRIGGER fail_cleanup ON sample_data.operations');
      assert.equal((await run(action)).exitCode, 0, action);
    }
    await assert.rejects(readFile(file), { code: 'ENOENT' });
  }));
