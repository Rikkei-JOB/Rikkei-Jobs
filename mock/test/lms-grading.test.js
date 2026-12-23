const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const { once } = require('node:events');
const { spawn } = require('node:child_process');
const net = require('node:net');
const path = require('node:path');
const express = require('express');
const { mountGrading } = require('../lms-grading');
const { users, courses } = require('../data.json');

const key = 'k'.repeat(20);

// Fixture đơn vị: mountGrading với dữ liệu giả, không cần chạy cả mock.
async function fixture(t, config = { LMS_GRADING_KEY: key }) {
  const enrollments = [{ lmsUserId: 'lms-sv-001', courseId: courses[0].courseId, progress: 10, score: null, status: 'IN_PROGRESS' }];
  const calls = [];
  const app = express();
  mountGrading(app, {
    users: () => users,
    courses: () => courses,
    enrollments: () => enrollments,
    update: body => {
      calls.push(body);
      if (body.progress === 999) return { error: { status: 400, code: 'VALIDATION_ERROR', message: 'progress phải là số từ 0 đến 100' } };
      const found = enrollments.find(e => e.lmsUserId === body.lmsUserId && e.courseId === body.courseId);
      if (!found) return { error: { status: 404, code: 'NOT_FOUND', message: 'Lượt ghi danh không tồn tại' } };
      Object.assign(found, body);
      return { enrollment: found };
    },
  }, config);
  const server = app.listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => { server.close(); server.closeAllConnections(); });
  const host = '127.0.0.1:' + server.address().port;
  const base = k => `http://${host}/lms-demo/grading/${k}`;
  const post = (k, body, headers = {}) => fetch(base(k) + '/enrollments', {
    method: 'POST',
    headers: { origin: 'http://' + host, 'Content-Type': 'application/json', ...headers },
    body: JSON.stringify(body),
  });
  return { base, post, enrollments, calls };
}

test('trang chấm tắt hẳn khi chưa đặt khóa hoặc khóa quá ngắn', async t => {
  for (const config of [{}, { LMS_GRADING_KEY: '' }, { LMS_GRADING_KEY: 'short' }]) {
    const { base, post } = await fixture(t, config);
    assert.equal((await fetch(base(key))).status, 404);
    assert.equal((await fetch(base(key) + '/enrollments')).status, 404);
    assert.equal((await post(key, {})).status, 404);
  }
});

test('khóa sai, rỗng hoặc khác độ dài trả 404, không phải 500', async t => {
  const { base } = await fixture(t);
  for (const wrong of ['x'.repeat(20), 'x', 'k'.repeat(200), '%20', '%E0%A4%A', key.slice(1)]) {
    assert.equal((await fetch(base(wrong) + '/enrollments')).status, 404, wrong);
  }
  assert.equal((await fetch('http://' + base(key).split('/')[2] + '/lms-demo/grading//enrollments')).status, 404);
});

test('trang HTML phục vụ khi đúng khóa và không bị cache hay nhúng khung', async t => {
  const { base } = await fixture(t);
  const response = await fetch(base(key));
  assert.equal(response.status, 200);
  assert.match(response.headers.get('content-type'), /text\/html/);
  const html = await response.text();
  assert.match(html, /Chấm khóa học – Campus LMS/);
  assert.doesNotMatch(html, /mô phỏng|môi trường phát triển/i);
  assert.equal(response.headers.get('cache-control'), 'no-store');
  assert.equal(response.headers.get('x-frame-options'), 'DENY');
  assert.equal(response.headers.get('referrer-policy'), 'no-referrer');
});

test('danh sách có tên sinh viên và khóa học, trả mảng rỗng khi chưa ghi danh', async t => {
  const { base, enrollments } = await fixture(t);
  const rows = await (await fetch(base(key) + '/enrollments')).json();
  assert.equal(rows.length, 1);
  const student = users.find(u => u.lmsUserId === 'lms-sv-001');
  assert.deepEqual(rows[0], {
    lmsUserId: 'lms-sv-001', studentName: student.fullName,
    courseId: courses[0].courseId, courseName: courses[0].name,
    progress: 10, score: null, status: 'IN_PROGRESS',
  });
  enrollments.length = 0;
  const empty = await fetch(base(key) + '/enrollments');
  assert.equal(empty.status, 200);
  assert.deepEqual(await empty.json(), []);
});

test('POST yêu cầu Origin cùng host và JSON', async t => {
  const { post, calls } = await fixture(t);
  const body = { lmsUserId: 'lms-sv-001', courseId: courses[0].courseId, status: 'COMPLETED' };
  assert.equal((await post(key, body, { origin: 'https://other.test' })).status, 403);
  assert.equal((await post(key, body, { origin: '' })).status, 403);
  assert.equal((await post(key, body, { 'Content-Type': 'text/plain' })).status, 403);
  assert.equal(calls.length, 0);
});

test('chấm thành công trả bản ghi mới và chuyển lỗi của luật dùng chung', async t => {
  const { post, enrollments } = await fixture(t);
  const id = { lmsUserId: 'lms-sv-001', courseId: courses[0].courseId };
  const ok = await post(key, { ...id, progress: 100, score: 8.5, status: 'COMPLETED' });
  assert.equal(ok.status, 200);
  assert.equal((await ok.json()).status, 'COMPLETED');
  assert.equal(enrollments[0].score, 8.5);
  const bad = await post(key, { ...id, progress: 999 });
  assert.equal(bad.status, 400);
  assert.match((await bad.json()).message, /progress/);
  assert.equal((await post(key, { lmsUserId: 'lms-sv-009', courseId: 'nope' })).status, 404);
  assert.equal((await post('x'.repeat(20), id)).status, 404);
});

test('đánh dấu hoàn thành bắt buộc có điểm, vì thiếu điểm thì Jobs không ghi nhận kỹ năng', async t => {
  const { post, enrollments } = await fixture(t);
  const id = { lmsUserId: 'lms-sv-001', courseId: courses[0].courseId };
  const noScore = await post(key, { ...id, status: 'COMPLETED' });
  assert.equal(noScore.status, 400);
  assert.match((await noScore.json()).message, /điểm/);
  assert.equal((await post(key, { ...id, status: 'COMPLETED', score: null })).status, 400);
  assert.equal(enrollments[0].status, 'IN_PROGRESS');
  assert.equal((await post(key, { ...id, status: 'COMPLETED', score: 7 })).status, 200);
  // Đã có điểm sẵn thì đổi trạng thái không cần gửi lại điểm; nhưng không được xóa điểm của khóa đã hoàn thành.
  assert.equal((await post(key, { ...id, score: null })).status, 400);
  assert.equal(enrollments[0].score, 7);
});

test('chỉ chuyển các trường được phép, bỏ qua trường lạ', async t => {
  const { post, calls } = await fixture(t);
  await post(key, { lmsUserId: 'lms-sv-001', courseId: courses[0].courseId, status: 'COMPLETED', score: 5, enrolledAt: 'x', role: 'ADMIN' });
  assert.deepEqual(Object.keys(calls[0]).sort(), ['courseId', 'lmsUserId', 'score', 'status']);
});

// ---------- Tích hợp với mock thật ----------

let child, base;
before(async () => {
  const server = net.createServer();
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const port = server.address().port;
  await new Promise(resolve => server.close(resolve));
  base = `http://127.0.0.1:${port}`;
  child = spawn(process.execPath, ['server.js'], {
    cwd: path.resolve(__dirname, '..'), windowsHide: true,
    env: { ...process.env, PORT: String(port), SERVICE_KEY: 'grading-key', LMS_GRADING_KEY: key },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  await new Promise((resolve, reject) => {
    child.stdout.once('data', resolve);
    child.once('error', reject);
    child.once('exit', code => reject(new Error(`mock exit ${code}`)));
  });
});
after(() => child?.kill());

test('mock thật: chấm xong thì LMS trả COMPLETED, khóa không vào nhật ký, reset làm trống', async () => {
  const lms = { 'X-Service-Key': 'grading-key', 'Content-Type': 'application/json' };
  const course = courses[0].courseId;
  const enroll = await fetch(`${base}/lms/enrollments`, {
    method: 'POST', headers: lms, body: JSON.stringify({ lmsUserId: 'lms-sv-001', courseId: course }),
  });
  assert.equal(enroll.status, 201);

  const page = `${base}/lms-demo/grading/${key}`;
  const listed = await (await fetch(page + '/enrollments')).json();
  assert.equal(listed.length, 1);

  const graded = await fetch(page + '/enrollments', {
    method: 'POST', headers: { origin: base, 'Content-Type': 'application/json' },
    body: JSON.stringify({ lmsUserId: 'lms-sv-001', courseId: course, progress: 100, score: 9, status: 'COMPLETED' }),
  });
  assert.equal(graded.status, 200);
  const seen = await (await fetch(`${base}/lms/enrollments/lms-sv-001`, { headers: lms })).json();
  assert.equal(seen[0].status, 'COMPLETED');
  assert.equal(seen[0].score, 9);

  // Giá trị sai bị từ chối giống PATCH /mock/enrollments.
  for (const bad of [{ score: 11 }, { score: -1 }, { progress: 101 }, { status: 'DONE' }]) {
    const response = await fetch(page + '/enrollments', {
      method: 'POST', headers: { origin: base, 'Content-Type': 'application/json' },
      body: JSON.stringify({ lmsUserId: 'lms-sv-001', courseId: course, ...bad }),
    });
    assert.equal(response.status, 400, JSON.stringify(bad));
  }
  const nulled = await fetch(page + '/enrollments', {
    method: 'POST', headers: { origin: base, 'Content-Type': 'application/json' },
    body: JSON.stringify({ lmsUserId: 'lms-sv-001', courseId: course, score: null }),
  });
  assert.equal(nulled.status, 400, 'khóa đã hoàn thành không được xóa điểm');
  const kept = await (await fetch(`${base}/lms/enrollments/lms-sv-001`, { headers: lms })).json();
  assert.equal(kept[0].score, 9);

  const log = JSON.stringify(await (await fetch(`${base}/mock/requests`)).json());
  assert.ok(!log.includes(key), 'khóa chấm không được vào /mock/requests');

  await fetch(`${base}/mock/reset`, { method: 'POST' });
  const after = await fetch(page + '/enrollments');
  assert.equal(after.status, 200);
  assert.deepEqual(await after.json(), []);
});
