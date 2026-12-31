import assert from 'node:assert/strict';
import test from 'node:test';
import bcrypt from 'bcryptjs';
import { randomUUID } from 'node:crypto';
import { allow, sessions } from '../edge/session.mjs';
import { destination, businessLogin } from '../edge/server.mjs';

const owner = 'tester-a';
const runId = randomUUID();
const origin = 'https://jobs-' + runId + '-g1.test.example';
const run = { owner, runId, generation: 1, state: 'READY', origin };
const req = { headers: { host: new URL(origin).host }, method: 'GET', url: '/' };
const session = { owner, runId, generation: 1, expires: Date.now() + 30000 };
test('wrongOwner', () => {
  assert.equal(allow(req, run, session), true);
  assert.equal(allow(req, run, { ...session, owner: 'b' }), false);
  for (const change of [{ runId: randomUUID() }, { generation: 2 }, { expires: Date.now() }]) {
    assert.equal(allow(req, run, { ...session, ...change }), false);
  }
  assert.equal(allow(req, { ...run, state: 'DRAINING' }, session), false);
  for (const url of ['/','/api/v1/auth/refresh','/api/v1/auth/sso','/lms-demo/login','/api/v1/files/cv']) {
    assert.equal(allow({ ...req, url, headers: { ...req.headers, 'x-owner': owner } }, run, null), false);
  }
  for (const headers of [{ host: 'other' }, { ...req.headers, origin: 'https://other' }]) {
    assert.equal(allow({ ...req, headers }, run, session), false);
  }
});
test('opaque host-only sessions expire, reject replay on another edge and throttle login', async () => {
  const secret = randomUUID();
  const hash = await bcrypt.hash(secret, 10);
  const store = sessions(run, hash);
  const cookie = await store.login(owner, secret);
  assert.match(cookie, /^__Host-sample=[a-f0-9]{64}; Path=\/; HttpOnly; Secure; SameSite=Strict; Max-Age=\d+$/);
  assert.doesNotMatch(cookie, /Domain/i);
  assert.equal(allow(req, run, store.read(cookie)), true);
  assert.equal(store.read(cookie + '; ' + cookie), undefined);
  assert.equal(sessions(run, hash).read(cookie), undefined);
  for (let i = 0; i < 5; i++) assert.equal(await store.login('other', secret), null);
  await assert.rejects(store.login(owner, secret), /LIMIT/);
});
test('allow only explicit web, gateway and Campus paths', () => {
  for (const path of ['//evil','http://evil','/api/v1/admin/users','/internal','/mock/requests','/admin',
    '/api/v1/auth/dev/sso-ticket','/api/v1/auth/google','/api/v1/auth/register-hr','/api/v1/company/internal',
    '/hr/%2e%2e/admin','/hr/../admin','/api/v1/me;/../admin','/_next/image','/lms-demo/grading/123']) {
    assert.equal(destination(path), null, path);
  }
  assert.equal(destination('/api/v1/auth/me'), 'gateway');
  assert.equal(destination('/hr'), 'web');
  assert.equal(destination('/lms-demo/login'), 'campus');
});
test('business credentials must match a scenario user and role', () => {
  const accounts = [{ id: randomUUID(), role: 'HR' }];
  const login = { accessToken: 'web-' + randomUUID(), user: accounts[0] };
  assert.equal(businessLogin(accounts, login), true);
  assert.equal(businessLogin([], login), false);
  assert.equal(businessLogin(accounts, { ...login, user: { ...accounts[0], role: 'ADMIN' } }), false);
});

test('revoking the grant or losing readiness blocks an existing browser session', async t => {
  const { edgeServer } = await import('../edge/server.mjs');
  const password = randomUUID();
  const config = { ...run, origin: 'http://127.0.0.1', hash: await bcrypt.hash(password, 10) };
  let enabled = true;
  let healthy = true;
  const server = edgeServer(config, async () => enabled, async () => {
    if (!healthy) throw new Error('UNHEALTHY');
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  t.after(() => server.close());
  config.origin += ':' + server.address().port;
  const submit = () => fetch(config.origin + '/_sample', { method: 'POST', redirect: 'manual',
    headers: { Origin: config.origin }, body: new URLSearchParams({ subject: owner, password }) });
  const response = await submit();
  assert.equal(response.status, 303);
  const cookie = response.headers.get('set-cookie').split(';')[0];
  const get = path => fetch(config.origin + path, { headers: { cookie } }).then(r => r.status);
  assert.equal(await get('/api/v1/auth/me'), 401);
  assert.equal(await get('/api/v1/admin/users'), 403);
  healthy = false;
  assert.equal(await get('/'), 503);
  healthy = true;
  enabled = false;
  assert.equal(await get('/'), 403);
  assert.equal((await submit()).status, 403);
});

test('failed proxy withdrawal revokes the grant and holds the port until a successful retry', async t => {
  const { routeManager } = await import('../edge/routes.mjs');
  const { projectSpec, services } = await import('../src/runs/project.mjs');
  const { tmpdir } = await import('node:os');
  const { join } = await import('node:path');
  const { access, mkdir, mkdtemp, rm, writeFile } = await import('node:fs/promises');
  const stateDir = await mkdtemp(join(tmpdir(), 'sample-route-'));
  t.after(() => rm(stateDir, { recursive: true, force: true }));
  const images = Object.fromEntries(services.map(name => [name, name + '@sha256:' + 'a'.repeat(64)]));
  const scenario = { ...run, env: 'demo', release: { images } };
  const host = { env: scenario.env, domain: 'sample.example', stateDir };
  const project = projectSpec(scenario, host);
  const grant = join(project.directory, 'grant', 'ready');
  await mkdir(join(project.directory, 'grant'), { recursive: true });
  await writeFile(grant, randomUUID());
  const labels = { ...project.labels, 'jobs.sample.edge': project.name };
  const events = [];
  let fail = true;
  const routes = routeManager({
    ...host,
    async proxy(action) {
      await assert.rejects(access(grant), { code: 'ENOENT' });
      events.push(action);
      if (fail) throw new Error('RELOAD_FAILED');
    },
    async docker(_, [kind, action]) {
      if (action === 'ls') return kind;
      if (action === 'inspect') return JSON.stringify([{ Id: kind, Config: { Labels: labels },
        State: { Running: true }, Labels: labels }]);
      if (kind === 'inspect') return JSON.stringify([{ State: { ExitCode: 0 } }]);
      events.push(kind === 'network' ? 'remove bridge' : kind);
    },
  });
  await assert.rejects(routes.unpublishRoute(scenario), /RELOAD_FAILED/);
  assert.deepEqual(events, ['remove']);
  fail = false;
  await routes.unpublishRoute(scenario);
  assert.deepEqual(events, ['remove', 'remove', 'stop', 'rm', 'remove bridge']);
});
