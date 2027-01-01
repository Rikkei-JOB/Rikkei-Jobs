import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import test from 'node:test';
import { spawnSync } from 'node:child_process';
import { buildTimeline } from '../../src/domain/calendar.mjs';
import { setTimeout as pause } from 'node:timers/promises';
import { getDocument, OPS } from 'pdfjs-dist/legacy/build/pdf.mjs';
import { references } from '../../src/store/references.mjs';
import { withStack } from '../support/stack.mjs';
import { scenario } from '../../src/scenarios.mjs';
import { cvCatalog } from '../../src/domain/profile.mjs';
import { internshipCatalog, learningCatalog } from '../../src/campus.mjs';
import { syncSearch } from '../../src/domain/search.mjs';

async function allRoles({ manifest, host, gateway, login, urls }, cvs) {
  let loginsOk = 0, readablePdfs = 0;
  const byOwner = new Map(cvs.map(cv => [cv.ownerId, cv.id]));
  for (const { kind, data } of manifest.items) {
    if (!['candidate', 'hr', 'mentor', 'staff'].includes(kind)) continue;
    await pause(460);
    const session = kind === 'hr' ? await (await fetch(gateway + '/api/v1/auth/login', {
      method: 'POST', redirect: 'error', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: data.email, password: host.internal.password }),
    })).json() : await login(data.lmsCode);
    assert.equal(session.user.id, data.id);
    assert.equal(session.user.role, data.role);
    loginsOk++;
    if (kind !== 'candidate') continue;
    const download = id => fetch(urls.mock + '/profile/cvs/' + id + '/pdf', {
      redirect: 'error', headers: { Authorization: 'Bearer ' + session.accessToken },
    });
    if (!readablePdfs) assert.equal((await download(cvs.find(cv => cv.ownerId !== data.id).id)).status, 403);
    const response = await download(byOwner.get(data.id));
    assert.equal(response.status, 200);
    const task = getDocument({ data: new Uint8Array(await response.arrayBuffer()), useSystemFonts: false });
    try {
      const doc = await task.promise;
      const page = await doc.getPage(1);
      const content = await page.getTextContent();
      assert.ok((await page.getOperatorList()).fnArray.includes(OPS.paintImageXObject), 'missing avatar');
      const text = content.items.map(i => i.str).join('').replace(/\s+/g, '');
      for (const value of [data.fullName, data.position.toUpperCase(), 'Học viện Công nghệ Minh Hải']) {
        assert.ok(text.includes(value.replace(/\s+/g, '')));
      }
      readablePdfs++;
      if (readablePdfs % 100 === 0) console.log(manifest.size, 'readable PDFs', readablePdfs);
    } finally {
      await task.destroy();
    }
  }
  if (manifest.size === 'full') {
    assert.equal(loginsOk, 1056);
    assert.equal(readablePdfs, 1000);
  } else {
    assert.equal(loginsOk, 116);
    assert.equal(readablePdfs, 100);
  }
  const baseline = JSON.parse(await host.internal.campus.snapshotCampus()).catalog.users.slice(0,6);
  assert.equal(baseline.length, 6);
  for (const { lmsUserId, role } of baseline) {
    await pause(460);
    assert.equal((await login(lmsUserId)).user.role, role);
  }
  console.log(manifest.size, 'logins', loginsOk, 'plus six baseline accounts');
}

for (const size of ['compact', 'full']) test('allRoles ' + size, t =>
  withStack({ group: 'all', size, web: true }, async stack => {
    const { manifest, host, run, pool, publish } = stack;
    assert.ok(scenario('UT-OFFER-01', manifest).items.length);
    const check = async action => {
      const report = await run(action, action === 'verify');
      console.log(size, action, report.phase, report.elapsedMs, report.counts.actual);
      assert.equal(report.exitCode, 0, JSON.stringify(report.conflicts.slice(0, 3)));
      return report;
    };
    const first = await check('seed');
    const repeat = await check('seed');
    assert.equal(repeat.counts.created, 0);
    const groups = {};
    for (const { group, kind } of manifest.items) {
      const counts = groups[group] ??= {};
      counts[kind] = (counts[kind] ?? 0) + 1;
    }
    console.log('SHARED_METRICS', JSON.stringify({ size, version: manifest.version, anchor: manifest.anchor,
      resources: first.counts.actual, seedMs: first.elapsedMs, repeatMs: repeat.elapsedMs, bytes: repeat.bytes, groups }));
    const { rows: [totals] } = await pool.query(`SELECT
      (SELECT count(*)::int FROM recruitment.applications) AS applications,
      (SELECT count(*)::int FROM recruitment.interview_schedules) AS schedules`);
    assert.deepEqual(totals, size === 'full' ? { applications: 800, schedules: 200 } :
      { applications: 100, schedules: 20 });
    const { writeGuide } = await import('../../src/catalog-report.mjs');
    const guide = await writeGuide({ client: pool, verify: () => run('verify', true), env: 'local' }, manifest);
    assert.ok(guide.includes('UT-OFFER-01') && !guide.includes(host.internal.password));
    const { accounts, scenarios } = JSON.parse(guide);
    assert.equal(accounts.length, size === 'full' ? 1056 : 116);
    assert.ok(scenarios.every(flow => flow.records.length && flow.records.every(record => record.id)));
    assert.equal((await pool.query("SELECT 1 FROM public.users WHERE role='ADMIN'")).rowCount, 0);
    const cvs = await cvCatalog(pool, manifest);
    const { courses, rows } = await learningCatalog(pool, manifest);
    assert.equal(rows.length, size === 'full' ? 200 : 20);
    const baseUsers = JSON.parse(await stack.campus.snapshotCampus()).catalog.users;
    assert.equal(baseUsers.length, 6);
    await publish({ cvs, courses, ...await internshipCatalog(pool, manifest) }, rows);
    const active = JSON.parse(await stack.campus.snapshotCampus());
    assert.deepEqual(active.catalog.users.slice(0, 6), baseUsers);
    assert.equal(active.catalog.users.length, 6 + accounts.filter(a => a.role !== 'HR').length);
    assert.equal((await (await fetch(stack.urls.mailhog + '/api/v2/messages')).json()).total, 0);
    const sample = manifest.items.find(i => i.kind === 'profile' && i.data.isPublic);
    const mix = { existing: randomUUID(), hidden: randomUUID(), sample: sample.data.id, q: 'mix' + randomUUID().replaceAll('-', '') };
    await pool.query(`UPDATE profile.candidate_profiles SET headline=$1,updated_at=clock_timestamp()
      WHERE user_id=$2`, [mix.q, mix.sample]);
    await pool.query(`INSERT INTO profile.candidate_profiles(user_id,full_name,email,headline,visibility,consent_at,updated_at,
      program,class_code,course_name)
      VALUES ($1,'Có sẵn','existing@example.test',$3,'PUBLIC',now(),now(),'IT','A1','Java'),
      ($2,'Ẩn','hidden@example.test',$3,'PRIVATE',NULL,now(),'IT','A1','Java')`, [mix.existing,mix.hidden,mix.q]);
    const company = manifest.items.find(i => i.key === 'demo/company/0001');
    await syncSearch({ client: pool, internal: host.internal, env: 'local', scopeId: 'shared', generation: 1 },
      company.data.id);
    await t.test('logins and PDF ownership', () => allRoles(stack, cvs));
    // Leave room in the gateway's rolling 300-request window for UI requests.
    await pause(30000);
    await t.test('browser flows', async () => {
      const timeline = buildTimeline(structuredClone(manifest.items), manifest.anchor);
      const demo = timeline.filter(i => i.group === 'demo' || i.group === 'shared').map(i =>
        [i.key, { id: i.data.id, lmsCode: i.data.lmsCode, email: i.data.email, offerRequest: i.data.offerRequest }]);
      const selected = Object.fromEntries(demo.filter(([key]) => /\/(candidate|hr|staff|mentor|application|job)\/000[12]$/.test(key)));
      const result = spawnSync('npm run test:e2e --prefix web -- --config=playwright.samples.config.ts e2e/sample-shared.spec.ts', {
        shell: true, stdio: 'inherit', windowsHide: true,
        env: { ...process.env, ...stack.browserEnv, SAMPLE_ACCOUNTS: JSON.stringify(selected),
          SAMPLE_MIX: JSON.stringify(mix), SAMPLE_GATEWAY: stack.gateway, SAMPLE_HR_PASSWORD: host.internal.password },
      });
      assert.equal(result.status, 0);
    });
    assert.equal((await run('clean')).exitCode, 3);
    assert.equal((await pool.query('SELECT 1 FROM profile.candidate_profiles WHERE user_id=$1',[mix.existing])).rowCount, 1);
  }));

test('only FK metadata is cached during an inspection', async () => {
  let metadata = 0, probes = 0;
  const client = { query: async sql => {
    if (sql.includes('pg_constraint')) {
      metadata++;
      return { rows: [{ schema: 'outside', name: 'sessions', local: ['user_id'], target: ['id'] }] };
    }
    return { rows: [{ realId: null }] };
  } };
  const probe = async () => { probes++; return []; };
  const rules = new Map([['candidate', { table: { schema: 'public', name: 'users', id: 'id' },
    crossDomain: probe, campus: probe, runs: probe, files: probe }]]);
  for (const pass of [1, 2]) {
    const cache = new Map();
    for (const realId of ['a', 'b']) {
      const edges = await references(client, { kind: 'candidate', realId }, rules, cache);
      assert.equal(edges.length, 1);
    }
    assert.equal(metadata, pass);
    assert.equal(probes, 8 * pass);
  }
});

test('SQL and file seed order is stable when resumed, with dependencies intact', async () => {
  const { orderSeed } = await import('../../src/engine/verify.mjs');
  const { buildManifest, toposort } = await import('../../src/manifest.mjs');
  const { adapters } = await import('../../src/domain/index.mjs');
  const registry = adapters();
  for (const size of ['compact', 'full']) {
    const manifest = buildManifest({ group: 'all', size }, { seed: 'sample', version: 'v1', anchor: '2026-12-31' });
    manifest.items.push(...[...new Set(manifest.items.map(i => i.kind))].flatMap(k => registry.get(k).resources?.(manifest) ?? []));
    const ops = toposort(manifest.items).map(item => ({ item, action: 'create' }));
    const ordered = orderSeed(ops, registry);
    const seen = new Set();
    let previous = '', stages = 0;
    for (const { item } of ordered) {
      assert.ok(item.dependsOn.every(dep => seen.has(dep)));
      seen.add(item.key);
      const kind = registry.get(item.kind).external ? item.kind : 'sql';
      if (previous !== kind) stages++;
      previous = kind;
    }
    assert.equal(stages, 5);
    assert.deepEqual(seen, new Set(ops.map(op => op.item.key)));
    const completed = new Set(ordered.slice(0, -100).map(op => op.item.key));
    const resume = ops.filter(op => !completed.has(op.item.key));
    assert.deepEqual(orderSeed(resume, registry), ordered.slice(-100));
    const reversed = [...ops].reverse().map(op => ({ ...op, action: 'delete' }));
    assert.equal(orderSeed(reversed, registry), reversed);
  }
});

test('registry covers every resource and rejects unaudited storage or missing probes', async () => {
  const { adapters } = await import('../../src/domain/index.mjs');
  const { auditRules } = await import('../../src/domain/references.mjs');
  const registry = adapters();
  auditRules(registry);
  for (const [kind, adapter] of registry) {
    const missing = new Map(registry);
    missing.delete(kind);
    assert.throws(() => auditRules(missing), /REFERENCE_RULE/);
    for (const probe of ['files','runs','campus','crossDomain']) {
      const changed = new Map(registry);
      changed.set(kind, { ...adapter, rule: { ...adapter.rule, [probe]: undefined } });
      assert.throws(() => auditRules(changed), /REFERENCE_RULE/);
    }
  }
  registry.set('newDomain', registry.get('candidate'));
  assert.throws(() => auditRules(registry), /REFERENCE_RULE/);
});

test('incomplete shared manifest cannot be published', async () => {
  const { checkShared } = await import('../../src/engine/verify.mjs');
  const result = await checkShared({ manifest: { size: 'full', items: [] }, entries: new Map() });
  assert.ok(result.some(f => f.code === 'INCOMPLETE_CATALOG'));
});

test('all contract scenarios are dependency-closed on both sizes', async () => {
  const { buildManifest, toposort } = await import('../../src/manifest.mjs');
  const { adapters } = await import('../../src/domain/index.mjs');
  const { flows } = await import('../../src/scenarios.mjs');
  const registry = adapters();
  assert.ok(Object.keys(flows).length >= 35);
  for (const size of ['compact', 'full']) {
    const manifest = buildManifest({ group: 'all', size }, { seed: 'sample', version: 'v1', anchor: '2026-12-31' });
    for (const id of Object.keys(flows)) {
      const m = scenario(id, manifest);
      if (id === 'NT-02') {
        const actor = m.items.find(i => i.key === 'demo/hr/0001');
        const target = m.items.find(i => i.key === 'testing/job/0001');
        assert.ok(actor?.data.companyId && target?.data.companyId, size);
        assert.notEqual(actor.data.companyId, target.data.companyId);
        assert.equal(target.data.status, 'APPROVED');
      }
      assert.ok(m.items.every(i => i.kind !== 'admin'));
      assert.ok(m.items.some(i => i.kind === 'staff'));
      assert.ok(m.items.length < manifest.items.length);
      const resources = [...new Set(m.items.map(i => i.kind))].flatMap(k => registry.get(k).resources?.(m) ?? []);
      assert.ok(toposort([...m.items, ...resources]).length);
      if (id.startsWith('UT-OFFER')) assert.equal(m.items.find(i => i.kind === 'application').data.scenario, id);
    }
    assert.throws(() => scenario('unrecognized', manifest), /UNKNOWN_SCENARIO/);
  }
});

test('recover interrupted stages, change version and seed groups out of order', () =>
  withStack({ group: 'all' }, async ({ registry, pool, host, manifest, run }) => {
    const { execute } = await import('../../src/engine/execute.mjs');
    const { buildManifest } = await import('../../src/manifest.mjs');
    const { auditSchema } = await import('../../src/domain/references.mjs');
    await pool.query('CREATE TABLE public.unreviewed_link (candidate_id uuid)');
    await assert.rejects(auditSchema(pool), /UNREVIEWED_REFERENCE_SCHEMA/);
    await pool.query('DROP TABLE public.unreviewed_link');
    const grouped = (group, action = 'seed', dryRun = false) => execute({ ...host, buildManifest }, {
      action, dryRun, group, env: 'local', scope: 'shared', size: 'compact',
    }, registry);
    const preview = await grouped('demo', 'seed', true);
    assert.equal(preview.exitCode, 0);
    const checked = async result => {
      const report = await result;
      assert.equal(report.exitCode, 0, JSON.stringify(report.conflicts.slice(0, 3)));
      return report;
    };
    for (const kind of ['candidate', 'companyLogo', 'profileImage', 'profilePdf', 'snapshot']) {
      const adapter = registry.get(kind);
      let interrupted = false;
      registry.set(kind, { ...adapter, async apply(ctx, op) {
        const receipt = await adapter.apply(ctx, op);
        if (!interrupted) {
          interrupted = true;
          throw new Error('SIMULATED_LOST_REPLY');
        }
        return receipt;
      } });
      const failed = await grouped('demo');
      assert.ok(interrupted, kind);
      assert.equal(failed.exitCode, 5);
      registry.set(kind, adapter);
    }
    const recovered = await checked(grouped('demo'));
    assert.equal(recovered.counts.actual, preview.counts.expected);
    host.version = manifest.version = 'v2';
    assert.ok((await checked(grouped('demo', 'update'))).counts.updated);
    await checked(grouped('bulk'));
    await checked(grouped('testing'));
    await checked(run('verify', true));
    assert.equal((await checked(run('seed'))).counts.created, 0);
    const staff = manifest.items.find(i => i.kind === 'staff');
    const id = randomUUID();
    await pool.query(`INSERT INTO public.google_hr_requests(id,email,full_name,status,reviewed_by)
      VALUES ($1,'outside@example.test','Team','PENDING',$2)`, [id, staff.data.id]);
    for (const action of ['clean','reset','update']) {
      const blocked = await run(action);
      assert.ok(blocked.conflicts.some(c => c.key === staff.key && c.code === 'REFERENCED'));
    }
    assert.equal((await pool.query('SELECT 1 FROM public.google_hr_requests WHERE id=$1', [id])).rowCount, 1);
  }));

test('Campus grades, new enrollments and other generations are never adopted', async () => {
  const { externalLinks } = await import('../../src/domain/references.mjs');
  const enrollment = { lmsUserId: 'learner', courseId: 'course', score: 8.2, progress: 100,
    status: 'COMPLETED', enrolledAt: '2026-12-31T00:00:00.000Z' };
  const user = { key: 'demo/candidate/0001', kind: 'candidate', data: { lmsCode: 'learner', id: '1' } };
  const course = { key: 'demo/course/0001', kind: 'course', data: { courseId: 'course', id: '2' } };
  const snapshot = { catalog: { users: [{ lmsUserId: 'learner' }], courses: [course.data] }, rows: [enrollment] };
  const campus = { snapshotCampus: async () => Buffer.from(JSON.stringify(snapshot)) };
  const links = async (outside = []) => externalLinks({ internal: { campus }, entries: new Map([['user', user]]),
    client: { query: async sql => ({ rows: sql.includes('learning.enrollments') ? [enrollment] : outside }) } },
  [user, course]);
  assert.equal((await links()).size, 0);
  assert.ok((await links([{ real_id: '1' }])).has(user.key));
  snapshot.rows = [{ ...enrollment, score: 9 }];
  assert.ok((await links()).has(user.key));
  snapshot.rows = [enrollment, { ...enrollment, lmsUserId: 'outside' }];
  assert.ok((await links()).has(course.key));
  snapshot.rows = [];
  assert.ok((await links()).has(user.key));
});

test('an empty initial scope refuses ownership by another scope or generation', async () => {
  const { withDb } = await import('../support/db.mjs');
  const { installRegistry, saveDataset, record, listEntries } = await import('../../src/store/registry.mjs');
  const { externalLinks } = await import('../../src/domain/references.mjs');
  await withDb(async client => {
    const scope = { env: 'local', scopeId: 'shared', generation: 1 };
    const item = { key: 'demo/job/0001', kind: 'job', data: { id: randomUUID() }, group: 'demo', dependsOn: [] };
    const check = async current => externalLinks({
      ...current, client, entries: new Map((await listEntries(client, current)).map(row => [row.key, row])),
    }, [item]);
    assert.equal((await check(scope)).size, 0);
    await installRegistry(client);
    assert.equal((await check(scope)).size, 0);
    await saveDataset(client, { ...scope, version: 'v1', seed: 'sample', anchor: '2026-12-31', size: 'compact', state: 'READY' });
    await record(client, { ...scope, ...item, version: 'v1', realId: item.data.id, fingerprint: 'initial' });
    for (const current of [{ ...scope, scopeId: randomUUID() }, { ...scope, generation: 2 }]) {
      assert.deepEqual(await listEntries(client, current), []);
      assert.equal((await check(current)).get(item.key)?.channel, 'runs');
    }
    assert.equal((await check({ ...scope, env: 'demo' })).size, 0);
  });
});
