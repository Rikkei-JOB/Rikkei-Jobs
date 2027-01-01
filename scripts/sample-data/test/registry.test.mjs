import assert from 'node:assert/strict';
import test from 'node:test';
import { adapters } from '../src/domain/index.mjs';
import { compatibleTarget, withDb } from './support/db.mjs';
import { preflight, preflightReport } from '../src/preflight.mjs';
import {
  installRegistry, readDataset, saveDataset, listEntries, record, forget,
} from '../src/store/registry.mjs';

const req = { env: 'demo', scope: 'shared', action: 'seed', size: 'full', group: 'all', dryRun: false };
const scope = { env: 'demo', scopeId: 'shared', generation: 1 };
const dataset = { ...scope, version: 'v1', seed: 'first', anchor: '2024-02-29', size: 'full', state: 'BUILDING' };
const entry = {
  ...scope, version: 'v1', key: 'demo/candidate/0001', kind: 'candidate', group: 'demo',
  realId: '123', fingerprint: 'initial', dependsOn: [], data: {},
};

test('cancellation history protects the intern, mentor and cancelling account', async () => {
  const registry = adapters();
  for (const role of ['candidate', 'mentor', 'staff', 'hr']) {
    const queries = [];
    await registry.get(role).rule.crossDomain({
      async query(sql) { queries.push(sql); return { rows: [] }; },
    }, { ...entry, kind: role });
    for (const field of ['user_id', 'mentor_id', 'cancelled_by']) {
      assert.ok(queries.some(sql => sql.includes('FROM assessment.evaluation_task_cancellations WHERE ' + field + '=$1')));
    }
  }
});

test('noSideEffects: dry-run and status inspect in READ ONLY without installing a schema', () => withDb(async pool => {
  const target = await compatibleTarget(pool);
  const schemaExists = async name =>
    (await pool.query('SELECT to_regnamespace($1) IS NOT NULL AS found', [name])).rows[0].found;
  await pool.query(`ALTER TABLE public.flyway_schema_history RENAME TO history;
    CREATE VIEW public.flyway_schema_history AS SELECT * FROM public.history
      WHERE current_setting('transaction_read_only') = 'on'`);
  const result = preflightReport(await preflight(target, { ...req, dryRun: true }));
  assert.equal(result.exitCode, 0);
  assert.equal(await schemaExists('sample_data'), false);
  assert.equal(await readDataset(pool, scope), null);
  assert.deepEqual(await listEntries(pool, scope), []);
  const status = await preflight({ ...target, allowWrites: false }, { ...req, action: 'status', dryRun: true });
  assert.ok(status.some(check => check.code === 'WRITES_DISABLED' && !check.ok));
  assert.equal(await schemaExists('sample_data'), false);
}));

test('a trusted name cannot mask release, Flyway checksum, failed or missing schema drift', () => withDb(async pool => {
  const target = await compatibleTarget(pool);
  assert.equal(preflightReport(await preflight(target, req)).exitCode, 0);
  await pool.query(`UPDATE assessment.flyway_schema_history SET checksum = 0 WHERE version = '6.1';
    UPDATE company.flyway_schema_history SET success = false WHERE version = '1';
    DROP TABLE profile.flyway_schema_history`);
  const result = preflightReport(await preflight({ ...target, release: 'wrong' }, req));
  assert.equal(result.exitCode, 4);
  assert.deepEqual(result.conflicts.map(c => c.code).sort(),
    ['FLYWAY_ASSESSMENT', 'FLYWAY_COMPANY', 'FLYWAY_PROFILE', 'RELEASE_MISMATCH']);
}));

test('missing host evidence, insufficient space and unsafe integrations block writes without disclosing errors', () => withDb(async pool => {
  const target = await compatibleTarget(pool);
  const evidence = await target.inspectHost();
  for (const [field, value] of Object.entries({
    availableBytes: 999, sampleDeliveryEnabled: false, mailHost: 'outside.invalid', mailPort: 25, mailhogHealthy: false,
    meetUrl: 'https://outside.invalid', meetProvider: 'real', aiProvider: 'real', mockHealthy: false,
    healthy: false, internalOnly: false, campus: 'real', volumesReady: false, backupToolsReady: false,
    release: 'wrong', revision: 'b'.repeat(40), writesEnabled: false,
  })) {
    const inspectHost = async () => ({ ...evidence, [field]: value });
    const result = preflightReport(await preflight({ ...target, inspectHost }, req));
    assert.equal(result.exitCode, 4, field);
  }
  for (const change of [
    { requiredBytes: {} }, { requiredBytes: { full: 0 } }, { allowWrites: 'true' }, { env: 'staging' },
    { release: 'wrong', inspectHost: async () => ({ ...evidence, release: 'wrong' }) },
    { inspectHost: async () => { throw new Error('private host error'); } },
  ]) {
    const result = preflightReport(await preflight({ ...target, ...change }, req));
    assert.equal(result.exitCode, 4);
    assert.doesNotMatch(JSON.stringify(result), /private/);
  }
}));

test('record rolls back with the business row when SQL fails', () => withDb(async pool => {
  const client = await pool.connect();
  try {
    await installRegistry(client);
    await saveDataset(client, dataset);
    await client.query('CREATE TABLE sentinel (id int PRIMARY KEY)');
    await client.query('BEGIN');
    try {
      await client.query('INSERT INTO sentinel VALUES ($1)', [123]);
      await record(client, entry);
      assert.equal((await listEntries(client, scope)).length, 1);
      await assert.rejects(client.query('INSERT INTO sentinel VALUES ($1)', [123]), { code: '23505' });
    } finally {
      await client.query('ROLLBACK');
    }
    assert.equal((await client.query('SELECT * FROM sentinel')).rowCount, 0);
    assert.deepEqual(await listEntries(client, scope), []);
  } finally {
    client.release();
  }
}));

test('reinstall preserves the calendar date, scoped ownership, files and dependency order', () => withDb(async pool => {
  const client = await pool.connect();
  try {
    await installRegistry(client);
    await client.query(`SET TIME ZONE 'Asia/Ho_Chi_Minh'`);
    await saveDataset(client, dataset);
    await record(client, entry);
    const second = { ...entry, key: 'demo/candidate/0002', realId: '124' };
    await record(client, second);
    const cv = {
      ...entry, key: 'demo/cv/0001', kind: 'cv', file: 'sample/example.pdf',
      dependsOn: [second.key, entry.key],
    };
    await record(client, cv);
    await installRegistry(client);
    assert.deepEqual(await readDataset(client, scope), dataset);
    assert.deepEqual(await listEntries(client, scope), [entry, second, cv]);
    for (const other of [{ env: 'local' }, { scopeId: 'other' }, { generation: 2 }]) {
      const isolated = { ...scope, ...other };
      assert.deepEqual(await listEntries(client, isolated), []);
      await saveDataset(client, { ...dataset, ...other });
      await record(client, { ...entry, ...other });
    }
    await assert.rejects(record(client, { ...entry, realId: '456' }), { code: '23505' });
    await assert.rejects(record(client, { ...entry, key: 'demo/candidate/0003' }), { code: '23505' });
    const updated = { ...cv, version: 'v2', fingerprint: 'next', dependsOn: [entry.key] };
    await record(client, updated, cv);
    await assert.rejects(record(client, updated, cv), /STALE_ENTRY/);
    await assert.rejects(forget(client, cv), /STALE_ENTRY/);
    assert.deepEqual(await listEntries(client, scope), [entry, second, updated]);
    await assert.rejects(forget(client, entry), { code: '23503' });
    await forget(client, updated);
    assert.deepEqual(await listEntries(client, scope), [entry, second]);
  } finally {
    client.release();
  }
}));

test('operation keys are unique per generation and error details never enter the ledger', () => withDb(async pool => {
  await installRegistry(pool);
  await saveDataset(pool, { ...dataset, errorCode: 'private error details' });
  assert.equal((await readDataset(pool, scope)).errorCode, 'UNKNOWN');
  const insert = generation => pool.query(`INSERT INTO sample_data.operations
    (env, scope_id, generation, operation_key, version, action, key, state)
    VALUES ($1,$2,$3,$4,$5,$6,$7,$8)`,
  ['demo', 'shared', generation, 'op', 'v1', 'create', entry.key, 'PENDING']);
  await insert(1);
  await assert.rejects(insert(1), { code: '23505' });
  await saveDataset(pool, { ...dataset, generation: 2 });
  await insert(2);
  await assert.rejects(pool.query('UPDATE sample_data.operations SET error_code = $1', ['raw details']), { code: '23514' });
}));

test('delivery projections are read-only and expose only the required kinds and ownership fields', () => withDb(async pool => {
  await installRegistry(pool);
  await saveDataset(pool, dataset);
  await record(pool, entry);
  await record(pool, { ...entry, key: 'demo/job/0001', kind: 'job', realId: '456' });
  await record(pool, { ...entry, key: 'demo/company/0001', kind: 'company', realId: '789' });
  const views = await pool.query(`
    SELECT table_name, is_updatable FROM information_schema.views
     WHERE table_schema='sample_data' AND table_name LIKE '%_delivery' ORDER BY table_name`);
  assert.deepEqual(views.rows.map(row => row.table_name), ['ai_delivery', 'identity_delivery', 'profile_delivery', 'recruitment_delivery']);
  assert.ok(views.rows.every(row => row.is_updatable === 'NO'));
  await record(pool, { ...entry, key: 'demo/profile/0001', kind: 'profile', dependsOn: [entry.key] });
  await record(pool, { ...entry, key: 'demo/cv/0001', kind: 'cv', realId: 'abc', dependsOn: ['demo/profile/0001'] });
  assert.deepEqual((await pool.query('SELECT * FROM sample_data.profile_delivery')).rows,
    [{ owner_id: '123', cv_id: 'abc' }]);
  assert.deepEqual((await pool.query('SELECT * FROM sample_data.ai_delivery')).rows, [{ real_id: '123' }]);
  const mail = await pool.query('SELECT * FROM sample_data.identity_delivery ORDER BY kind');
  assert.deepEqual(mail.rows.map(row => row.kind), ['candidate', 'company']);
  assert.deepEqual(Object.keys(mail.rows[0]), ['kind', 'real_id', 'dataset']);
  assert.deepEqual(JSON.parse(mail.rows[0].dataset), ['demo', 'shared', 1]);
  assert.equal((await pool.query('SELECT * FROM sample_data.recruitment_delivery')).rowCount, 3);
}));
