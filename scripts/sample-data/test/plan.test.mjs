import assert from 'node:assert/strict';
import test from 'node:test';
import { fingerprint, observeRows, plan } from '../src/engine/plan.mjs';
import { references } from '../src/store/references.mjs';
import { withDb } from './support/db.mjs';

const req = { env: 'local', scope: 'shared', group: 'all', action: 'seed', size: 'compact', dryRun: true };
const account = {
  key: 'demo/candidate/0001', kind: 'candidate', group: 'demo', dependsOn: [],
  data: { email: 'sample@example.test', lmsCode: 'LMS-123' },
};
const profile = { key: 'demo/profile/0001', kind: 'profile', group: 'demo', dependsOn: [account.key], data: {} };
const manifest = { version: 'v2', anchor: '2024-02-29', seed: 'a', size: 'compact', items: [account] };

function entry(item, id = '123', extra = {}) {
  return {
    ...item, data: {}, version: 'v1', env: req.env, scopeId: 'shared', generation: 1, realId: id,
    fingerprint: fingerprint({ id, ...item.data }), ...extra,
  };
}
const owned = entry(account);
const row = { id: owned.realId, ...account.data };
const present = observeRows(account, owned, [row], []);
const absent = observeRows(account, undefined, [], []);
const conflictCodes = p => p.conflicts.map(f => f.code);
const actions = p => p.orderedOps.map(op => [op.action, op.item.key]);

function preview(action, observed, entries = [owned], items = [account], options = {}) {
  return plan({ ...req, action, ...options }, { ...manifest, items }, entries,
    new Map([[account.key, observed], [profile.key, absent]]));
}

test('preserveTeam: case-insensitive email alone blocks the entire request', () => {
  const team = { id: '999', email: 'SAMPLE@example.test', lmsCode: 'OTHER' };
  const p = preview('seed', observeRows(account, undefined, [team], []), [], [account, profile]);
  assert.equal(p.orderedOps.length, 0);
  assert.deepEqual(conflictCodes(p), ['UNOWNED']);
});

test('matching ID, LMS code or a second natural key never transfers ownership', () => {
  const withId = { ...account, data: { ...account.data, id: '99' } };
  for (const team of [{ id: 99 }, { id: 98, lmsCode: 'LMS-123' }]) {
    assert.deepEqual(conflictCodes(preview('seed', observeRows(withId, undefined, [team], []), [], [withId])),
      ['UNOWNED']);
  }
  const duplicate = { id: '456', email: 'SAMPLE@example.test' };
  for (const rows of [[row, duplicate], [duplicate]]) {
    assert.deepEqual(conflictCodes(preview('update', observeRows(account, owned, rows, []))), ['UNOWNED']);
  }
  assert.deepEqual(conflictCodes(preview('clean', { ...present, byId: { id: '999' } })), ['UNOWNED']);
});

test('fingerprints compare stored business fields in canonical order, excluding only named fields', () => {
  const a = { ...row, settings: { z: 5, a: [3, 4] }, last_seen: 1 };
  const b = { settings: { a: [3, 4], z: 5 }, ...row, last_seen: 2 };
  const receipt = fingerprint(a, ['last_seen']);
  assert.equal(receipt, fingerprint(b, ['last_seen']));
  assert.notEqual(fingerprint(a), fingerprint(b));
  const observed = observeRows(account, owned, [b], [], { operationalFields: ['last_seen'] });
  assert.equal(observed.fingerprint, receipt);
  for (const action of ['seed', 'update', 'clean', 'reset', 'status', 'verify']) {
    const p = preview(action, observed, [owned], [account, profile]);
    assert.deepEqual(conflictCodes(p), action === 'verify' ? ['MODIFIED', 'MISSING'] : ['MODIFIED']);
    assert.equal(p.orderedOps.length, 0);
  }
});

test('unverified inspections and changed file contents or paths fail closed', () => {
  for (const observation of [
    undefined, { ...present, references: undefined }, { ...present, fingerprint: null },
    { ...present, byNaturalKey: false }, { ...present, references: {} },
  ]) {
    assert.ok(preview('reset', observation).conflicts.length);
  }
  const file = entry(account, '123', { file: 'cv/1.pdf', fingerprint: 'previous' });
  for (const evidence of [{ file: 'cv/1.pdf', fingerprint: 'changed' }, { file: 'other.pdf', fingerprint: 'previous' }]) {
    const p = preview('clean', { ...present, ...evidence }, [file]);
    assert.equal(p.orderedOps.length, 0);
    assert.ok(p.conflicts.length);
  }
});

test('verify reports every missing target in empty and partial datasets without writes', () => {
  const items = [profile, account];
  const empty = preview('verify', absent, [], items);
  assert.deepEqual(empty.orderedOps, []);
  assert.deepEqual(empty.conflicts, [
    { key: account.key, code: 'MISSING' },
    { key: profile.key, code: 'MISSING' },
  ]);

  const partial = preview('verify', present, [owned], items);
  assert.deepEqual(partial.orderedOps, []);
  assert.deepEqual(partial.conflicts, [{ key: profile.key, code: 'MISSING' }]);
  assert.deepEqual(preview('status', absent, [], items).orderedOps, []);
});

test('all six commands preserve intact data, restore absent rows and order changes by dependency', () => {
  for (const action of ['status', 'verify']) {
    assert.deepEqual(actions(preview(action, present)), []);
  }
  const items = [profile, account];
  assert.deepEqual(actions(preview('seed', absent, [], items)), [['create', account.key], ['create', profile.key]]);
  assert.deepEqual(actions(preview('seed', present, [owned], items)), [['preserve', account.key], ['create', profile.key]]);
  const repair = preview('seed', absent).orderedOps[0];
  assert.equal(repair.action, 'create');
  assert.equal(repair.entry, owned);
  assert.deepEqual(actions(preview('update', present)), [['update', account.key]]);
  assert.deepEqual(actions(preview('update', present, [{ ...owned, version: 'v2' }])), [['preserve', account.key]]);

  const child = entry(profile, '456');
  const observations = new Map([[account.key, present], [profile.key, observeRows(child, child, [{ id: '456' }], [])]]);
  const run = action => plan({ ...req, action }, manifest, [owned, child], observations);
  assert.deepEqual(actions(run('update')), [['update', account.key], ['preserve', profile.key]]);
  assert.deepEqual(actions(run('clean')), [['delete', profile.key], ['delete', account.key]]);
  assert.deepEqual(actions(run('reset')), [['delete', profile.key], ['delete', account.key], ['create', account.key]]);
  observations.get(profile.key).references.push({ relation: 'untracked' });
  assert.deepEqual(actions(run('clean')), []);
  assert.deepEqual(conflictCodes(run('clean')), ['REFERENCED']);
});

test('group clean/reset keep staff used by another group and delete only selected dependents', () => {
  const staff = entry({ ...account, kind: 'staff', key: 'shared/staff/0001', group: 'shared' });
  const demo = entry({ ...profile, dependsOn: [staff.key] }, '456');
  const other = { ...demo, key: 'bulk/profile/0001', group: 'bulk', realId: '789' };
  const observed = new Map([[staff.key, { ...present, references: [
    { kind: 'profile', realId: '789', relation: 'owner' },
  ] }], [demo.key, observeRows(demo, demo, [{ id: '456' }], [])]]);
  for (const action of ['clean', 'reset']) {
    const result = plan({ ...req, group: 'demo', action }, { ...manifest, items: [staff, demo] },
      [staff, other, demo], observed);
    assert.deepEqual(result.conflicts, []);
    assert.deepEqual(result.orderedOps.filter(op => op.action === 'delete').map(op => op.item.key), [demo.key]);
    assert.ok(result.orderedOps.some(op => op.action === 'preserve' && op.entry === staff));
    assert.ok(result.orderedOps.every(op => op.entry !== other));
  }
});

test('clean all keeps every run, other environments and six legacy logins outside the registry', () => {
  const runs = ['first', 'second'].map(scopeId => ({ ...owned, scopeId }));
  const logins = Array.from({ length: 6 }, (_, i) => ({ id: String(i), email: 'legacy' + i + '@example.test' }));
  const p = preview('clean', observeRows(account, owned, [...logins, row], []),
    [owned, ...runs, { ...owned, env: 'demo' }]);
  assert.deepEqual(p.orderedOps.map(op => op.entry), [owned]);
  const one = preview('clean', present, [owned, ...runs], [account], { scope: 'run', runId: 'first' });
  assert.deepEqual(one.orderedOps.map(op => op.entry), [runs[0]]);
  assert.ok(preview('clean', present, [owned, { ...owned, generation: 2 }]).conflicts.length);
});

test('registry ID mismatch and duplicate planned natural keys block before any creates', () => {
  const swapped = { ...account, data: { id: 'wrong' } };
  assert.deepEqual(conflictCodes(preview('update', present, [owned], [swapped])), ['UNOWNED']);
  for (const data of [{ email: 'SAMPLE@example.test' }, { lmsCode: 'LMS-123' }]) {
    const duplicate = { ...account, key: 'demo/candidate/0002', data };
    const p = plan(req, { ...manifest, items: [account, duplicate] }, [],
      new Map([[account.key, absent], [duplicate.key, absent]]));
    assert.deepEqual(conflictCodes(p), ['DUPLICATE_IDENTITY']);
    assert.equal(p.orderedOps.length, 0);
  }
});

test('an external edge cannot borrow a same-ID child from another run or generation', () => {
  const child = entry(profile, '456');
  for (const override of [{ scopeId: 'other' }, { generation: 2 }, { channel: 'runs' }]) {
    const edge = { kind: 'profile', realId: '456', relation: 'owner', ...override };
    const p = plan({ ...req, action: 'clean' }, manifest, [owned, child], new Map([
      [account.key, { ...present, references: [edge] }],
      [profile.key, observeRows(profile, child, [{ id: '456' }], [])],
    ]));
    assert.deepEqual(conflictCodes(p), ['REFERENCED']);
    assert.equal(p.orderedOps.length, 0);
  }
});

test('preview digest is stable for apply and binds version, scope, checksums and references', () => {
  const check = (request = {}, target = {}, observation = {}) =>
    plan({ ...req, ...request }, { ...manifest, ...target }, [owned], new Map([
      [account.key, { ...present, ...observation }],
    ])).digest;
  assert.equal(check(), check({ dryRun: false }));
  assert.notEqual(check(), check({ group: 'demo' }));
  assert.notEqual(check(), check({}, { version: 'v3' }));
  assert.notEqual(check(), check({}, {}, { fingerprint: 'changed' }));
  const edge = realId => ({ kind: 'profile', realId, relation: 'owner' });
  assert.notEqual(check({}, {}, { references: [edge(1)] }), check({}, {}, { references: [edge(2)] }));
  assert.equal(check({}, {}, { references: [edge(1), edge(2)] }), check({}, {}, { references: [edge(2), edge(1)] }));
});

test('pg_catalog captures composite cascading FKs, non-FKs and explicit external rules', () => withDb(async pool => {
  await pool.query(`
    CREATE TABLE accounts(id text PRIMARY KEY, campus text, code text, UNIQUE(campus,code));
    CREATE TABLE profiles(id int PRIMARY KEY, campus text, owner text,
      FOREIGN KEY(campus,owner) REFERENCES accounts(campus,code) ON DELETE CASCADE);
    CREATE TABLE audit_log(actor text);
    INSERT INTO accounts VALUES ('123','A','x'),('456','B','x');
    INSERT INTO profiles VALUES (100,'B','x'),(200,'A','x');
  `);
  const empty = async () => [];
  const rule = {
    table: { schema: 'public', name: 'accounts', id: 'id' },
    crossDomain: async (client, e) => (await client.query(
      "SELECT 'audit' AS relation FROM audit_log WHERE actor=$1", [e.realId])).rows,
    campus: empty, files: empty, runs: empty,
  };
  const rules = new Map([['candidate', rule], ['profile', {
    ...rule, table: { schema: 'public', name: 'profiles', id: 'id' },
  }]]);
  const inspect = async () => ({ ...present, references: await references(pool, owned, rules) });
  const withFk = await inspect();
  assert.deepEqual(withFk.references.map(e => [e.kind, e.realId]), [['profile', '200']]);
  assert.deepEqual(conflictCodes(preview('clean', withFk)), ['REFERENCED']);
  const child = entry(profile, '200');
  const observed = new Map([[owned.key, withFk], [child.key, observeRows(profile, child, [{ id: '200' }], [])]]);
  const clean = e => plan({ ...req, action: 'clean' }, manifest, [owned, e], observed);
  assert.deepEqual(actions(clean(child)), [['delete', profile.key], ['delete', account.key]]);
  assert.deepEqual(conflictCodes(clean({ ...child, dependsOn: [] })), ['REFERENCED']);
  await pool.query('DELETE FROM profiles WHERE id=200');
  assert.deepEqual((await inspect()).references, []);
  await pool.query("INSERT INTO audit_log VALUES ('123')");
  assert.deepEqual(conflictCodes(preview('reset', await inspect())), ['REFERENCED']);
  await pool.query('DELETE FROM audit_log');
  for (const name of ['crossDomain', 'campus', 'files', 'runs']) {
    const probe = rule[name];
    rule[name] = undefined;
    await assert.rejects(inspect, /MISSING_REFERENCE_RULE/);
    rule[name] = async () => [{ relation: name }];
    assert.deepEqual(conflictCodes(preview('update', await inspect())), ['REFERENCED']);
    rule[name] = probe;
  }
  await assert.rejects(references(pool, owned, new Map()), /MISSING_REFERENCE_RULE/);
}));
