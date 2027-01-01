import assert from 'node:assert/strict';
import test from 'node:test';
import { buildManifest, toposort } from '../src/manifest.mjs';

const request = {
  env: 'local', action: 'seed', scope: 'shared', dryRun: true, size: 'compact', group: 'all',
};
const options = { version: 'v1', seed: 'fixture', anchor: '2028-02-29' };
const groups = ['demo', 'testing', 'bulk'];
const levels = ['student', 'intern', 'fresher', 'junior', 'middle', 'senior'];

function union(...manifests) {
  const items = new Map();
  for (const { items: group } of manifests) {
    for (const item of group) {
      if (items.has(item.key)) {
        assert.equal(item.group, 'shared');
        assert.deepEqual(items.get(item.key), item);
      }
      items.set(item.key, item);
    }
  }
  return [...items.values()].sort((a, b) => a.key < b.key ? -1 : 1);
}

test('stableAcrossGroups', () => {
  for (const size of ['compact', 'full']) {
    const build = group => buildManifest({ ...request, size, group }, options);
    const all = build('all');
    const [demo, testing, bulk] = groups.map(build);
    for (const order of [
      [bulk, demo, testing], [bulk, testing, demo], [demo, testing, bulk],
      [demo, bulk, testing], [testing, demo, bulk], [testing, bulk, demo],
    ]) {
      assert.deepEqual(union(...order), all.items);
    }
  }
});

function counts(size) {
  const { items } = buildManifest({ ...request, size }, options);
  const profiles = items.filter(item => item.kind === 'profile');
  const byGroup = {};
  for (const { kind, group, key } of items) {
    assert.match(key, new RegExp('^' + group + '/' + kind + '/[0-9]+$'));
    if (group === 'shared') continue;
    const index = groups.indexOf(group);
    assert.notEqual(index, -1);
    byGroup[kind] ??= [0, 0, 0];
    byGroup[kind][index]++;
  }
  assert.deepEqual(items.filter(i => i.group === 'shared').map(i => i.kind), ['staff']);
  return {
    byGroup,
    levels: levels.map(level => profiles.filter(p => p.data.level === level).length),
    accounts: items.filter(i => ['candidate', 'hr', 'mentor', 'staff'].includes(i.kind)).length,
  };
}

test('compact and full preserve exact quotas and share only one staff account', () => {
  const compact = counts('compact');
  assert.deepEqual(compact.byGroup, {
    candidate: [10, 30, 60], profile: [10, 30, 60], cv: [10, 30, 60],
    company: [1, 2, 2], hr: [2, 4, 4], job: [6, 12, 12], application: [15, 35, 50],
    interview: [4, 10, 6], mentor: [1, 2, 2], course: [2, 4, 4],
  });
  assert.deepEqual(compact.levels, [30, 20, 25, 15, 8, 2]);
  assert.equal(compact.accounts, 116);
  const full = counts('full');
  assert.deepEqual(full.byGroup, {
    candidate: [50, 150, 800], profile: [50, 150, 800], cv: [50, 150, 800],
    company: [3, 5, 12], hr: [6, 10, 24], job: [20, 40, 90], application: [80, 220, 500],
    interview: [20, 70, 110], mentor: [3, 5, 7], course: [5, 10, 15],
  });
  assert.deepEqual(full.levels, [300, 200, 250, 150, 80, 20]);
  assert.equal(full.accounts, 1056);
});

test('version never changes identity or choices, seed changes choices only', () => {
  const base = buildManifest(request, options);
  const updated = buildManifest(request, { ...options, version: 'v2' });
  assert.deepEqual(updated, { ...base, version: 'v2' });
  const changed = buildManifest(request, { ...options, seed: 'other' });
  assert.deepEqual(changed.items.map(i => i.key), base.items.map(i => i.key));
  assert.notDeepEqual(changed.items, base.items);
});

test('each group is dependency-closed with distinct local applications and profiles', () => {
  for (const size of ['compact', 'full']) {
    for (const group of groups) {
      const { items } = buildManifest({ ...request, size, group }, options);
      const byKey = new Map(items.map(i => [i.key, i]));
      const seen = new Set();
      const applied = new Map();
      const dependencyKinds = {
        candidate: [], profile: ['candidate'], cv: ['profile'], company: [], hr: ['company'],
        job: ['company', 'hr'], application: ['candidate', 'cv', 'job'],
        interview: ['application'], staff: [], mentor: [], course: ['mentor', 'staff'],
      };
      for (const item of toposort(items.toReversed())) {
        assert.ok(item.group === 'shared' || item.group === group);
        const deps = item.dependsOn.map(key => {
          assert.ok(seen.has(key));
          return byKey.get(key);
        });
        assert.deepEqual(deps.map(i => i.kind).sort(), dependencyKinds[item.kind]);
        if (item.kind === 'application') {
          const key = deps.find(i => i.kind === 'candidate').key;
          const cv = deps.find(i => i.kind === 'cv');
          assert.deepEqual(byKey.get(cv.dependsOn[0]).dependsOn, [key]);
          const job = deps.find(i => i.kind === 'job').key;
          if (!applied.has(key)) applied.set(key, new Set());
          assert.ok(!applied.get(key).has(job));
          applied.get(key).add(job);
        }
        seen.add(item.key);
      }
      assert.equal(seen.size, items.length);
      assert.ok(items.some(i => i.kind === 'candidate' && !applied.has(i.key)));
      assert.ok([...applied.values()].some(jobs => jobs.size > 1));
      const profiles = items.filter(i => i.kind === 'profile');
      assert.equal(new Set(profiles.map(p => p.dependsOn[0])).size, profiles.length);
      assert.deepEqual(new Set(profiles.map(p => p.data.isPublic)), new Set([true, false]));
      assert.deepEqual(new Set(profiles.map(p => p.data.incomplete)), new Set([true, false]));
      assert.ok(profiles.every(p => p.data.readOnlyRefs.includes('skills')));
    }
  }
});

test('application dates span the last twelve local calendar months and clamp month ends', () => {
  function dates(anchor) {
    const { items } = buildManifest(request, { ...options, anchor });
    return [...new Set(items.filter(i => i.kind === 'application').map(i => i.data.date))].sort();
  }
  assert.deepEqual(dates('2028-02-29'), [
    '2027-03-29', '2027-04-29', '2027-05-29', '2027-06-29', '2027-07-29', '2027-08-29',
    '2027-09-29', '2027-10-29', '2027-11-29', '2027-12-29', '2028-01-29', '2028-02-29',
  ]);
  assert.deepEqual(dates('2027-03-31'), [
    '2026-04-30', '2026-05-31', '2026-06-30', '2026-07-31', '2026-08-31', '2026-09-30',
    '2026-10-31', '2026-11-30', '2026-12-31', '2027-01-31', '2027-02-28', '2027-03-31',
  ]);
  assert.throws(() => dates('2027-02-29'), /INVALID_ANCHOR/);
});

test('retain the creation anchor on replay and replace it only on explicit shared reset', () => {
  const first = buildManifest({ ...request, anchor: options.anchor }, { ...options, anchor: undefined });
  assert.equal(first.anchor, options.anchor);
  const later = { ...request, anchor: '2029-01-01' };
  assert.deepEqual(buildManifest(later, first), first);
  assert.deepEqual(buildManifest({ ...request, action: 'reset' }, first), first);
  assert.equal(buildManifest({ ...later, action: 'reset' }, first).anchor, later.anchor);
  assert.throws(() => buildManifest(request, { ...options, anchor: undefined }), /INVALID_ANCHOR/);
});

test('toposort rejects duplicate, dangling and cyclic dependencies', () => {
  const a = { key: 'a', dependsOn: [] };
  const b = { key: 'b', dependsOn: ['a'] };
  assert.deepEqual(toposort([b, a]), [a, b]);
  assert.throws(() => toposort([{ ...a, key: '' }]), /MISSING/);
  assert.throws(() => toposort([a, b, a]), /DUPLICATE/);
  assert.throws(() => toposort([b]), /MISSING/);
  assert.throws(() => toposort([{ ...a, dependsOn: ['b'] }, b]), /CYCLE/);
});
