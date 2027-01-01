const { test } = require('node:test');
const assert = require('node:assert/strict');
const { once } = require('node:events');
const bcrypt = require('bcryptjs');
const express = require('express');
const { mountPortal } = require('../lms-portal');
const { users } = require('../data.json');

const origin = 'https://campus.example.test';
const jobs = 'https://jobs.example.test';
const password = 'sample password';
const payload = { state: 'a'.repeat(32), account: 'candidate1@rikkeijobs.test', password };
const config = { LMS_PORTAL_ORIGIN: origin, MOCK_WEB_ORIGIN: jobs, LMS_PORTAL_HASH: bcrypt.hashSync(password, 10) };

async function fixture(t, options = {}, active = () => []) {
  const app = express();
  const issued = [];
  const reset = mountPortal(app, () => users, id => {
    issued.push(id);
    return { ticket: 'f'.repeat(32) };
  }, { ...config, ...options }, active);
  const server = app.listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => { server.close(); server.closeAllConnections(); });
  const url = 'http://127.0.0.1:' + server.address().port + '/lms-demo/';
  const post = (body, cookie = '', path = 'authorize', from = origin) => fetch(url + path, {
    method: 'POST', headers: { origin: from, 'Content-Type': 'application/json', cookie },
    body: JSON.stringify(body),
  });
  const session = async cookie => (await fetch(url + 'session', { headers: { cookie } })).json();
  return { url, issued, post, session, reset };
}

test('Campus LMS uses clear labels and explains which password to use', async t => {
  const { url } = await fixture(t);
  const login = await fetch(url + 'login');
  assert.equal(login.status, 200);
  const html = await login.text();
  assert.equal(html.match(/src="data:image\/webp;base64,/g)?.length, 3);
  assert.match(html, /href="\/lms-demo\/portal\.css"/);
  const css = await fetch(url + 'portal.css');
  assert.equal(css.status, 200);
  assert.equal((await css.text()).match(/data:font\/woff2;base64,/g)?.length, 3);
  assert.match(html, /Email hoặc mã LMS<\/label>/);
  assert.match(html, /Không nhập mật khẩu LMS của trường/);
  assert.doesNotMatch(html, /mô phỏng|mẫu|môi trường phát triển/i);
});

test('Campus LMS dùng bố cục và chấm slide giống trang đăng nhập Rikkei Jobs', async t => {
  const { url } = await fixture(t);
  const html = await (await fetch(url + 'login')).text();
  // Form đứng trước slide trong DOM để điện thoại và phím Tab gặp form trước.
  assert.ok(html.indexOf('aria-labelledby="title"') < html.indexOf('class="campus"'));
  assert.match(html, /<section class="card" aria-labelledby="title">/);
  assert.match(html, /role="group" aria-label="Chọn ảnh"/);
  for (const n of [1, 2, 3]) assert.match(html, new RegExp(`aria-label="Ảnh ${n} trên 3"`));
  assert.equal(html.match(/aria-current="true"/g)?.length, 1);
  for (const old of ['Ảnh trước', 'Ảnh tiếp theo', 'Phát ảnh', 'id="counter"']) assert.ok(!html.includes(old), old);
  const css = await (await fetch(url + 'portal.css')).text();
  assert.match(css, /linear-gradient\(112deg, #FFF1F2/);
  assert.match(css, /\.dots \{[^}]*background: rgb\(0 0 0 \/ 50%\)/);
});

test('portal is opt-in and rejects unsafe configuration', async t => {
  const { post } = await fixture(t, { LMS_PORTAL_ORIGIN: '' });
  assert.equal((await post(payload)).status, 404);
  for (const extra of [{ MOCK_WEB_ORIGIN: 'http://public.test' }, { LMS_PORTAL_HASH: '' },
    { LMS_PORTAL_ADMIN_HASH: config.LMS_PORTAL_HASH }]) {
    assert.throws(() => mountPortal(express(), () => users, null, { ...config, ...extra }));
  }
});

test('only sample users from this origin can receive a ticket for the configured Jobs site', async t => {
  const { issued, post } = await fixture(t);
  assert.equal((await post(payload, '', 'authorize', 'https://other.test')).status, 403);
  assert.equal((await post({ ...payload, state: 'short' })).status, 400);
  assert.equal((await post({ ...payload, password: 'wrong' })).status, 401);
  assert.equal((await post({ ...payload, account: 'test@example.test' })).status, 401);
  assert.equal((await post({ ...payload, account: 'lms-ad-001' })).status, 401);
  const response = await post({ ...payload, redirect: 'https://other.test', role: 'ADMIN' });
  assert.equal((await response.json()).callback, jobs + '/sso-callback#ticket=' + 'f'.repeat(32) + '&state=' + payload.state);
  assert.deepEqual(issued, ['lms-sv-001']);
});

test('remembering a session requires consent and logout invalidates the cookie', async t => {
  const { issued, post, session, reset } = await fixture(t);
  const onceOnly = await post(payload);
  assert.doesNotMatch(onceOnly.headers.get('set-cookie') || '', /rj-lms=[a-f0-9]{64}/);
  issued.length = 0;
  const result = await post({ ...payload, remember: true });
  const header = result.headers.get('set-cookie');
  assert.match(header, /HttpOnly/);
  assert.match(header, /Secure/);
  assert.match(header, /SameSite=Lax/);
  assert.match(header, /Max-Age=900/);
  const cookie = header.match(/__Secure-rj-lms=[a-f0-9]{64}/)[0];
  assert.equal((await session(cookie)).account.email, payload.account);
  const resume = { state: payload.state, resume: true };
  assert.equal((await post(resume, cookie)).status, 200);
  assert.equal((await post({}, cookie, 'logout')).status, 204);
  assert.equal((await post(resume, cookie)).status, 401);
  assert.deepEqual(issued, ['lms-sv-001', 'lms-sv-001']);
  const second = await post({ ...payload, remember: true });
  const other = second.headers.get('set-cookie').match(/__Secure-rj-lms=[a-f0-9]{64}/)[0];
  reset();
  assert.equal((await session(other)).account, null);
});

test('an expired LMS session cannot issue a second ticket', async t => {
  const { issued, post } = await fixture(t);
  const result = await post({ ...payload, remember: true });
  const cookie = result.headers.get('set-cookie').split(';')[0];
  const expired = Date.now() + 16 * 60_000;
  t.mock.method(Date, 'now', () => expired);
  assert.equal((await post({ state: payload.state, resume: true }, cookie)).status, 401);
  assert.deepEqual(issued, ['lms-sv-001']);
});

test('admin requires a separate password and rate limiting also covers aliases', async t => {
  const { issued, post } = await fixture(t, { LMS_PORTAL_ADMIN_HASH: bcrypt.hashSync('admin test', 10) });
  const admin = { ...payload, account: 'lms-ad-001' };
  assert.equal((await post(admin)).status, 401);
  assert.equal((await post({ ...admin, password: 'admin test' })).status, 200);
  for (let n = 0; n < 6; n++) assert.equal((await post({ ...payload, password: 'wrong' })).status, 401);
  assert.equal((await post({ ...payload, account: 'lms-sv-001' })).status, 429);
  assert.deepEqual(issued, ['lms-ad-001']);
});

test('temporary demo passwords expire, remain account specific and cannot enable disabled Admin', async t => {
  const hash = bcrypt.hashSync('temporary fixture', 10);
  const entry = { hash, expires: Date.now() + 60000 };
  const { post } = await fixture(t, { LMS_PORTAL_TEMPORARY: JSON.stringify({
    'lms-sv-001': entry, 'lms-mt-001': { hash, expires: Date.now() - 1 }, 'lms-ad-001': entry,
  }) });
  const send = account => post({ ...payload, account, password: 'temporary fixture' });
  assert.equal((await send('lms-sv-001')).status, 200);
  assert.equal((await send('lms-sv-002')).status, 401);
  assert.equal((await send('lms-mt-001')).status, 401);
  assert.equal((await send('lms-ad-001')).status, 401);
  assert.equal((await post(payload)).status, 200);
});

test('portal restricts synthetic accounts to the active catalog and retires saved sessions', async t => {
  const staff = { lmsUserId: 'lms-extended', email: 'staff@sample.rikkeijobs.test', fullName: 'Cán bộ', role: 'STAFF' };
  const candidate = { ...staff, role: 'CANDIDATE', email: 'sv@sample.rikkeijobs.test', lmsUserId: 'lms-other' };
  const admin = { ...staff, role: 'ADMIN', email: 'admin@sample.rikkeijobs.test', lmsUserId: 'lms-extra' };
  let active = [staff, candidate, admin];
  const staffPassword = require('node:crypto').randomUUID();
  const { post, issued, session } = await fixture(t, { LMS_PORTAL_STAFF_HASH: bcrypt.hashSync(staffPassword, 10) }, () => active);
  const login = (account, secret = password) => post({ ...payload, account, password: secret, remember: true });
  assert.equal((await login('lms-unlisted-009')).status, 401);
  assert.equal((await login(admin.lmsUserId)).status, 401);
  assert.equal((await login(staff.email)).status, 401);
  assert.equal((await login(candidate.lmsUserId)).status, 200);
  const result = await login(staff.email.toUpperCase(), staffPassword);
  assert.equal(result.status, 200);
  const cookie = result.headers.get('set-cookie').split(';')[0];
  assert.equal((await session(cookie)).account.email, staff.email);
  active = [{ ...staff, role: 'MENTOR' }];
  assert.equal((await session(cookie)).account, null);
  assert.equal((await post({ state: payload.state, resume: true }, cookie)).status, 401);
  assert.deepEqual(issued, [candidate.lmsUserId, staff.lmsUserId]);
});

test('staff cannot reuse a candidate password even with a different salt', async t => {
  const staff = { lmsUserId: 'lms-extended', email: 'staff@sample.rikkeijobs.test', role: 'STAFF' };
  const { post } = await fixture(t, { LMS_PORTAL_STAFF_HASH: bcrypt.hashSync(password, 10) }, () => [staff]);
  assert.equal((await post({ ...payload, account: staff.lmsUserId })).status, 401);
});
