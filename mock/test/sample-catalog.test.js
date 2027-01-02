const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const net = require('node:net');
const { randomUUID } = require('node:crypto');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { privateAddress } = require('../sample-catalog');
const { createCampus, campusIdentity, campusBundle } = require('../../scripts/sample-data/src/campus.mjs');
const { buildManifest } = require('../../scripts/sample-data/src/manifest.mjs');
const base = require('../data.json');

const key = randomUUID();
const service = randomUUID();
const grading = randomUUID();
const internal = randomUUID();
const person = i => ({
  ...campusIdentity({ key: 'demo/candidate/' + String(i).padStart(4, '0'), kind: 'candidate' }),
  fullName: 'Học viên ' + i,
});
const users = [person(1)];
const courses = [{ courseId: 'sample-java', name: 'Java', skills: ['JAVA'] }];
const row = {
  lmsUserId: users[0].lmsUserId, courseId: courses[0].courseId, progress: 0,
  score: null, status: 'ENROLLED', enrolledAt: '2026-12-20T08:00:00+07:00',
};
const team = { ...row, lmsUserId: base.users[0].lmsUserId, courseId: base.courses[0].courseId, score: 8 };
const bundle = { version: 'v1', catalog: { users, courses }, rows: [row] };

async function fixture(t, enabled = true, dev = false, protectedMode = false) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'catalog-'));
  const file = path.join(dir, 'enrollments.json');
  fs.writeFileSync(file, JSON.stringify([team]));
  const probe = net.createServer().listen(0, '127.0.0.1');
  await once(probe, 'listening');
  const port = probe.address().port;
  await new Promise(resolve => probe.close(resolve));
  const url = 'http://127.0.0.1:' + port;
  let child;
  async function stop() {
    if (child && child.exitCode === null && !child.signalCode) {
      const exited = once(child, 'exit');
      child.kill();
      await exited;
    }
  }
  t.after(async () => {
    await stop();
    fs.rmSync(dir, { recursive: true, force: true });
  });
  async function restart(samples = enabled) {
    await stop();
    child = spawn(process.execPath, ['server.js'], {
      cwd: path.resolve(__dirname, '..'), windowsHide: true,
      env: {
        PORT: String(port), SERVICE_KEY: service, LMS_STATE_FILE: file, LMS_GRADING_KEY: grading,
        LMS_SAMPLE_KEY: key, INTERNAL_SERVICE_KEY: internal,
        ...(protectedMode && { LMS_SAMPLE_PROTECTED_TICKETS: 'true' }),
        ...(samples && { LMS_SAMPLE_ENABLED: 'true' }), ...(dev && { LMS_SAMPLE_DEV_TICKETS: 'true' }),
      },
    });
    let errors = '';
    child.stderr.on('data', chunk => { errors += chunk; });
    await Promise.race([once(child.stdout, 'data'), once(child, 'close').then(() => {
      if (errors.includes('Restore the base catalog before disabling samples')) {
        throw new Error('restore base required');
      }
      assert.fail('mock exited');
    })]);
  }
  await restart();
  const request = (route, body, headers, method = body ? 'POST' : 'GET') => fetch(url + route, {
    method, headers: { 'Content-Type': 'application/json', 'X-Service-Key': service, ...headers },
    body: JSON.stringify(body),
  });
  const api = (action, body, headers) => request('/internal/samples/catalog/' + action, body,
    { 'X-Sample-Key': key, ...headers });
  const client = createCampus({ url, key });
  const snapshot = async () => JSON.parse(await client.snapshotCampus());
  const grade = (subject, score) => request('/lms-demo/grading/' + grading + '/enrollments',
    { ...subject, score, progress: 100, status: 'COMPLETED' }, { Origin: url });
  async function publish(data) {
    const release = await client.freezeCampus();
    try {
      await client.stageCatalog(data);
      await client.activateCatalog(data.version);
    } finally { await release(); }
  }
  return { file, request, restart, api, client, snapshot, grade, publish, url };
}

test('disabling samples requires restoring the base catalog before restart', async t => {
  const { publish, client, file, restart, snapshot, request, api } = await fixture(t);
  await publish(bundle);
  const before = await snapshot();
  await assert.rejects(restart(false), /restore base required/);
  assert.deepEqual(JSON.parse(fs.readFileSync(file)), before.rows);
  await restart();
  assert.deepEqual(await snapshot(), before);
  const release = await client.freezeCampus();
  try { await client.restoreCatalog('base'); } finally { await release(); }
  await restart(false);
  assert.equal((await api('snapshot', { expectedVersion: 'base' })).status, 404);
  assert.deepEqual(await (await request('/lms/enrollments/' + team.lmsUserId)).json(), [team]);
  assert.deepEqual(await (await request('/lms/enrollments/' + row.lmsUserId)).json(), []);
});

test('surviveRestart', async t => {
  const { request, client, restart, snapshot, grade, file } = await fixture(t);
  const receipt = await client.stageCatalog(bundle);
  assert.equal(receipt.realId, 'v1');
  assert.match(receipt.fingerprint, /^[a-f0-9]{64}$/);
  assert.deepEqual(await client.stageCatalog(bundle), receipt);
  await restart();
  const staged = { visible: (await request('/lms/students/' + row.lmsUserId)).ok };
  assert.equal(staged.visible, false);
  assert.equal((await grade(team, 9)).status, 200);
  const release = await client.freezeCampus();
  await client.activateCatalog('v1');
  await release();
  assert.equal((await grade(row, 7)).status, 200);
  async function visible() {
    const { catalog, rows } = await snapshot();
    return { grade: rows.find(x => x.lmsUserId === row.lmsUserId), baseUsers:
      catalog.users.filter(u => base.users.some(x => x.lmsUserId === u.lmsUserId)).length };
  }
  assert.equal((await request('/lms/sso/tickets', { lmsUserId: row.lmsUserId })).status, 404);
  assert.equal((await request('/mock/reset', {})).status, 423);
  assert.equal((await request('/mock/reload', {})).status, 200);
  const before = await visible();
  assert.equal(before.grade.score, 7);
  await restart();
  const after = await visible();
  assert.deepEqual(after.grade, before.grade);
  assert.equal(after.baseUsers, 6);
  assert.equal((await snapshot()).rows[0].score, 9);
  assert.deepEqual(JSON.parse(fs.readFileSync(file)), (await snapshot()).rows);
  assert.equal((await request('/lms/students/' + row.lmsUserId)).status, 200);
});

test('restore invalidates old sample tickets and preserves legacy logins and grades', async t => {
  const { client, publish, request, snapshot } = await fixture(t, true, true);
  await publish(bundle);
  const issue = async lmsUserId => (await request('/lms/sso/tickets', { lmsUserId })).json();
  const old = await issue(row.lmsUserId);
  const legacy = await issue(team.lmsUserId);
  assert.ok(old.ticket && legacy.ticket);
  const release = await client.freezeCampus();
  await client.restoreCatalog('base');
  assert.deepEqual((await snapshot()).rows, [team]);
  await client.restoreCatalog('v1');
  await release();
  assert.equal((await request('/lms/sso/verify', old)).status, 404);
  assert.equal((await request('/lms/sso/verify', legacy)).status, 200);
  const log = await (await request('/mock/requests')).text();
  for (const secret of [old.ticket, legacy.ticket, key, '/internal/samples/', users[0].email]) {
    assert.ok(!log.includes(secret));
  }
});

test('pair ownership protects new team enrollments and a last-minute teacher grade', async t => {
  const { request, client, publish, grade, snapshot } = await fixture(t);
  await publish(bundle);
  const other = { lmsUserId: row.lmsUserId, courseId: team.courseId };
  assert.equal((await request('/lms/enrollments', other)).status, 201);
  await assert.rejects(client.stageCatalog({ ...bundle, version: 'take', rows: [row, { ...row, ...other }] }));
  await client.stageCatalog({ ...bundle, version: 'v2', rows: [{ ...row, progress: 70 }] });
  assert.equal((await grade(row, 10)).status, 200);
  const release = await client.freezeCampus();
  await assert.rejects(client.activateCatalog('v2'));
  await assert.rejects(client.restoreCatalog('base'));
  await client.stageCatalog({ ...bundle, version: 'v3' });
  await client.activateCatalog('v3');
  await release();
  const { rows } = await snapshot();
  assert.equal(rows.length, 3);
  assert.equal(rows.find(r => r.courseId === row.courseId).score, 10);
  assert.equal(rows.filter(r => r.courseId === team.courseId).length, 2);
});

test('rejects duplicate ids, base collisions, invalid roles, revisions and paths', async t => {
  const { client, snapshot } = await fixture(t);
  const stage = (catalog, version = 'bad') => client.stageCatalog({ version, catalog, rows: [] });
  for (const catalog of [
    { courses: [base.courses[0]] }, { courses: [...courses, ...courses] },
    { users: [base.users[0]] }, { users: [{ ...users[0], role: 'ADMIN' }] },
    { users: [{ ...users[0], email: base.users[1].email.toUpperCase() }] },
    { lmsResults: { [team.lmsUserId]: [] } },
  ]) await assert.rejects(stage(catalog));
  await assert.rejects(stage({}, '../escape'));
  await client.stageCatalog(bundle);
  await assert.rejects(stage({}, 'v1'));
  await assert.rejects(client.activateCatalog('v1'));
  assert.equal((await snapshot()).version, 'base');
});

test('private only, disabled by default, rejects wrong key, forwarded requests, stale versions', async t => {
  for (const ip of ['127.0.0.1', '::1', '::ffff:172.18.0.4', '10.0.0.3']) assert.ok(privateAddress(ip));
  for (const ip of ['8.8.8.8', '::ffff:8.8.8.8', '2001:db8::1']) assert.ok(!privateAddress(ip));
  const off = await fixture(t, false);
  const body = { expectedVersion: 'base' };
  assert.equal((await off.api('snapshot', body)).status, 404);
  const { api, request } = await fixture(t);
  assert.equal((await api('snapshot', body, { 'X-Sample-Key': service })).status, 404);
  assert.equal((await api('snapshot', body, { 'X-Forwarded-For': '127.0.0.1' })).status, 404);
  assert.equal((await api('snapshot', { expectedVersion: 'old' })).status, 409);
  assert.equal((await api('freeze', {})).status, 409);
  assert.equal(await (await request('/mock/requests')).text(), '[]');
});

test('freeze fences grading, enrollment and reset through restart and expires without release', async t => {
  const { api, grade, request, restart, client } = await fixture(t);
  const body = { expectedVersion: 'base' };
  const release = await client.freezeCampus();
  assert.equal((await grade(team, 5)).status, 423);
  assert.equal((await request('/mock/reset', {})).status, 423);
  assert.equal((await request('/lms/enrollments', row)).status, 423);
  await restart();
  assert.equal((await grade(team, 5)).status, 423);
  assert.equal((await api('release', { ...body, lease: 'foreign' })).status, 423);
  assert.equal((await api('freeze', body)).status, 423);
  await release();
  const lock = await (await api('freeze', { ...body, ttlMs: 80 })).json();
  assert.ok(lock.lease);
  await new Promise(resolve => setTimeout(resolve, 120));
  assert.equal((await grade(team, 5)).status, 200);
  assert.equal((await api('snapshot', { ...body, lease: lock.lease })).status, 423);
  assert.equal((await api('restore', { ...body, lease: lock.lease, version: 'base' })).status, 423);
});

test('full Manifest users fit the private parser and live LMS and JD/CV lookups refresh together', async t => {
  const { publish, snapshot, request } = await fixture(t);
  const manifest = buildManifest({ scope: 'shared', group: 'all', size: 'full' },
    { version: '1', seed: 'fixed', anchor: '2026-12-29' });
  const people = manifest.items.filter(x => ['candidate', 'mentor', 'staff'].includes(x.kind))
    .map(item => ({ ...campusIdentity(item), fullName: 'Học viên ' + item.key }));
  const job = { ...base.jobs[0], jobId: randomUUID() };
  const data = campusBundle(manifest, { users: people, jobs: [job] });
  assert.equal(people.length, 1016);
  assert.ok(JSON.stringify(data).length > 102400);
  assert.equal((await request('/lms/enrollments', data)).status, 413);
  await publish(data);
  assert.equal((await snapshot()).catalog.users.length, 1022);
  const jd = await request('/internal/jobs/' + job.jobId + '/application-context', undefined,
    { 'X-Internal-Key': internal });
  assert.deepEqual(await jd.json(), job);
});

test('failed row write leaves old version usable after grading and restart', async t => {
  const { file, client, snapshot, grade, restart } = await fixture(t);
  await client.stageCatalog(bundle);
  const release = await client.freezeCampus();
  fs.mkdirSync(file + '.tmp');
  await assert.rejects(client.activateCatalog('v1'));
  fs.rmdirSync(file + '.tmp');
  await release();
  assert.equal((await grade(team, 6)).status, 200);
  await restart();
  const current = await snapshot();
  assert.equal(current.version, 'base');
  assert.equal(current.rows[0].score, 6);
});

test('a modified staged file cannot be published under a verified receipt', async t => {
  const { client, file, snapshot } = await fixture(t);
  await client.stageCatalog(bundle);
  const staged = path.join(path.dirname(file), 'sample-catalog', 'version-v1.json');
  const bytes = fs.readFileSync(staged, 'utf8');
  fs.writeFileSync(staged, bytes.replace(users[0].fullName, 'Modified'));
  const release = await client.freezeCampus();
  await assert.rejects(client.activateCatalog('v1'));
  await release();
  assert.equal((await snapshot()).version, 'base');
});

test('service-only directory returns filtered active samples, with no base accounts or private metadata', async t => {
  const { request, publish } = await fixture(t, true, true);
  const route = '/lms/sso/sample-users';
  const student = { ...person(2), scenario: 'NT-01', classCode: 'private' };
  assert.equal((await request(route, undefined, { 'X-Service-Key': '' }, 'GET')).status, 401);
  await publish({ ...bundle, catalog: { users: [person(1), student], courses } });
  assert.equal((await request(route, undefined, { 'X-Forwarded-For': '192.0.2.1' })).status, 404);
  const page = async query => (await request(route + '?' + query)).json();
  assert.deepEqual(await page('size=1&page=1'), { items: [person(2)], total: 2 });
  assert.deepEqual(await page('role=CANDIDATE&q=0002&scenario=nt-01'), { items: [person(2)], total: 1 });
  assert.deepEqual(await page('role=ADMIN'), { items: [], total: 0 });
  assert.deepEqual(await page('id=lms-unlisted-009'), { items: [], total: 0 });
  assert.deepEqual(await page('id=' + student.lmsUserId), { items: [person(2)], total: 1 });
  assert.equal((await request(route + '?size=1234567')).status, 400);
});

test('non-local catalog allows exact lookup only', async t => {
  const { request, publish } = await fixture(t);
  await publish(bundle);
  assert.equal((await request('/lms/sso/sample-users')).status, 404);
  const exact = await request('/lms/sso/sample-users?id=' + users[0].lmsUserId);
  assert.deepEqual(await exact.json(), { items: users, total: 1 });
});

test('protected Campus denies dev access even with both flags set and checks the authenticated role', async t => {
  const { request, publish } = await fixture(t, true, true, true);
  await publish(bundle);
  assert.equal((await request('/lms/sso/sample-users')).status, 404);
  assert.equal((await request('/lms/sso/tickets', { lmsUserId: 'lms-ad-001' })).status, 404);
  assert.equal((await request('/lms/sso/tickets', { lmsUserId: 'lms-ad-001', protectedRole: 'ADMIN' })).status, 201);
  const issue = protectedRole => request('/lms/sso/tickets', { lmsUserId: row.lmsUserId, protectedRole });
  assert.equal((await issue()).status, 404);
  assert.equal((await issue('STAFF')).status, 404);
  assert.equal((await issue('CANDIDATE')).status, 201);
});
