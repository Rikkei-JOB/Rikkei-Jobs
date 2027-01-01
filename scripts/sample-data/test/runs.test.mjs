import assert from 'node:assert/strict';
import test from 'node:test';
import { buildManifest } from '../src/manifest.mjs';
import { parseRequest } from '../src/request.mjs';
import { runRegistry } from '../src/runs/registry.mjs';
import { authorize } from '../src/runs/auth.mjs';
import { scenario } from '../src/scenarios.mjs';
import { installRegistry } from '../src/store/registry.mjs';
import { withDb } from './support/db.mjs';

const a = { subject: 'alice', environments: ['demo', 'local'], permissions: ['read', 'manage:run'] };
const b = { ...a, subject: 'bob' };
const req = parseRequest(['seed', '--scope=run', '--env=demo', '--size=compact', '--apply',
  '--requestId=create-1', '--scenario=NT-01'], a);
const options = { version: 'v1', seed: 'fixture', anchor: '2026-12-29' };
const manifest = buildManifest(req, options);
const release = { images: { web: 'example/web@sha256:' + 'a'.repeat(64) } };

test('retrySameOwner', { timeout: 30000 }, () => withDb(async pool => {
  await installRegistry(pool);
  await installRegistry(pool);
  const { reserve, get } = runRegistry(pool, release);
  // Force both initial reads to miss. This exercises the INSERT conflict
  // path even if one connection would otherwise win before the second read.
  const barrier = Promise.withResolvers();
  let inserts = 0;
  const concurrent = runRegistry({
    async query(sql, values) {
      if (sql.startsWith('INSERT INTO sample_data.runs')) {
        if (++inserts === 2) barrier.resolve();
        await barrier.promise;
      }
      return pool.query(sql, values);
    },
  }, release);
  const [first, retry] = await Promise.all([concurrent.reserve(a, req, manifest), concurrent.reserve(a, req, manifest)]);
  assert.equal(inserts, 2);
  assert.equal(retry.runId, first.runId);
  assert.deepEqual(first, retry);
  assert.equal(first.state, 'RESERVED');
  assert.equal(first.generation, 1);
  assert.equal((await pool.query('SELECT * FROM sample_data.runs')).rowCount, 1);
  for (const change of [{ scenario: 'NT-02' }, { size: 'full' }, { group: 'testing' }]) {
    await assert.rejects(reserve(a, { ...req, ...change }, manifest), /CONFLICT/);
  }
  assert.notEqual((await reserve(b, req, manifest)).runId, first.runId);
  assert.notEqual((await reserve(a, { ...req, env: 'local' }, manifest)).runId, first.runId);
  for (const action of ['status', 'verify', 'reset', 'clean', 'update', 'open']) {
    assert.throws(() => authorize(b, first, action), /DENIED/);
    await assert.rejects(get(b, req.env, first.runId, action), /DENIED/);
  }
  assert.throws(() => authorize({ ...a, environments: [] }, first, 'status'), /DENIED/);
  assert.throws(() => authorize({ ...a, permissions: ['read'] }, first, 'reset'), /DENIED/);
  assert.throws(() => authorize({ ...b, manageAllRuns: 'true' }, first, 'reset'), /DENIED/);
  assert.deepEqual(await get({ ...b, manageAllRuns: true }, req.env, first.runId, 'verify'), first);
}));

test('reservation pins the filtered scenario and images across release and date changes', () => withDb(async pool => {
  await installRegistry(pool);
  const source = structuredClone(manifest);
  for (const item of source.items) item.data.credentials = { token: 'discard' };
  const registry = runRegistry(pool, { ...release, auth: 'discard' });
  await assert.rejects(registry.reserve(a, { ...req, dryRun: true }, source), /DENIED/);
  await assert.rejects(registry.reserve({ ...a, permissions: ['read'] }, req, source), /DENIED/);
  await assert.rejects(registry.reserve(a, { ...req, scenario: 'unknown' }, source), /UNKNOWN_SCENARIO/);
  assert.throws(() => runRegistry(pool, { images: { web: 'web:latest' } }), /RELEASE/);
  const first = await registry.reserve(a, req, source);
  assert.deepEqual(first.snapshot, scenario(req.scenario, manifest));
  assert.deepEqual(first.references, ['skills']);
  assert.deepEqual(first.release, release);
  assert.doesNotMatch(JSON.stringify((await pool.query('SELECT * FROM sample_data.runs')).rows), /discard/);
  const later = runRegistry(pool, { images: { web: 'example/web@sha256:' + 'b'.repeat(64) } });
  const newer = buildManifest(req, { ...options, version: 'v2', anchor: '2027-01-01' });
  assert.deepEqual(await later.reserve(a, req, newer), first);
  assert.deepEqual(await later.get(a, req.env, first.runId, 'reset'), first);
  await assert.rejects(pool.query("UPDATE sample_data.runs SET snapshot='{}'"), /IMMUTABLE/);
}));

test('only one builder wins, inventory survives retries, and access requires READY', () => withDb(async pool => {
  await installRegistry(pool);
  const { reserve, transition, recordResources, get } = runRegistry(pool, release);
  const run = await reserve(a, req, manifest);
  assert.throws(() => authorize(a, run, 'open'), /NOT_READY/);
  await assert.rejects(transition(run, 'RESERVED', 'READY'), /INVALID/);
  const attempts = await Promise.allSettled([1, 2].map(() => transition(run, 'RESERVED', 'BUILDING')));
  assert.equal(attempts.filter(t => t.status === 'fulfilled').length, 1);
  const building = await get(a, run.env, run.runId, 'status');
  assert.equal(building.state, 'BUILDING');
  await assert.rejects(transition({ ...building, generation: 2 }, 'BUILDING', 'READY'), /STALE/);
  const resources = [{ kind: 'volume', name: 'test-db' }, { kind: 'network', name: 'test-net' }];
  await recordResources(building, resources);
  await recordResources(building, resources);
  const ready = await transition(building, 'BUILDING', 'READY');
  authorize(a, ready, 'open');
  assert.deepEqual(ready.resources, resources);
  assert.deepEqual(await reserve(a, req, manifest), ready);
  await assert.rejects(recordResources(building, resources), /STALE/);
  const failed = await transition(ready, 'READY', 'RECOVERY_REQUIRED');
  assert.throws(() => authorize(a, failed, 'open'), /NOT_READY/);
  await assert.rejects(transition(failed, 'RECOVERY_REQUIRED', 'READY'), /INVALID/);
}));
