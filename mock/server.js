const meetRoomKeys = require('./meet-rooms')();
const express = require('express');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { mountJdCv } = require('./jd-cv');
const { mountPortal, sampleRole, legacy } = require('./lms-portal');
const { privateAddress } = require('./sample-catalog');

const PORT = process.env.PORT || 9000;
const SERVICE_KEY = process.env.SERVICE_KEY || 'dev-key';
const DATA_FILE = process.env.MOCK_DATA_FILE || path.join(__dirname, 'data.json');

let base, db;
const tickets = new Map();    // ticket -> { lmsUserId, issuedAt }
const store = require('./lms-state')(process.env.LMS_STATE_FILE);
const enrollments = store.rows;       // { lmsUserId, courseId, progress, score, status, enrolledAt }
const batchMembers = [];      // { batchId, lmsUserId, addedAt }
const meetRooms = [];         // { roomId, roomUrl, title, startAt, endAt }
const requestLog = [];        // 100 request gần nhất

const ENROLLMENT_STATUSES = ['ENROLLED', 'IN_PROGRESS', 'COMPLETED'];

const load = () => {
  const data = JSON.parse(fs.readFileSync(DATA_FILE, 'utf8'));
  const localOwner = process.env.MOCK_CV_OWNER_ID;
  if (localOwner) {
    for (const cv of data.cvs || []) {
      if (cv.ownerId === '30000000-0000-0000-0000-000000000001') cv.ownerId = localOwner;
    }
  }
  return data;
};
base = load();

function issueTicket(lmsUserId) {
  const ticket = crypto.randomBytes(16).toString('hex');
  const issuedAt = new Date().toISOString();
  tickets.set(ticket, { lmsUserId, issuedAt, role: findUser(lmsUserId).role });
  // Allow identity-service to enforce expiry and detect replay, then reclaim old tickets.
  setTimeout(() => tickets.delete(ticket), 5 * 60_000).unref();
  return { ticket, issuedAt };
}

const app = express();
const campus = require('./sample-catalog').mountCatalog(app, store, () => base, batchMembers, (data, previous) => {
  const retired = new Set((previous.users || []).map(user => user.lmsUserId));
  for (const [id, ticket] of tickets) if (retired.has(ticket.lmsUserId)) tickets.delete(id);
  db = data;
});
db = campus.merge(base);
const frozen = res => res.status(423).json({ code: 'CAMPUS_FROZEN' });
// Trang chấm của giảng viên phải mount trước mountPortal và trước bộ ghi nhật ký (khóa nằm trong đường dẫn).
require('./lms-grading').mountGrading(app, {
  users: () => db.users || [],
  courses: () => db.courses || [],
  enrollments: () => enrollments,
  update: (body) => applyEnrollmentUpdate(body),
});
const sampleUsers = () => campus.catalog.users || [];
const resetPortal = mountPortal(app, () => base.users || [], issueTicket, process.env, sampleUsers);
app.use(express.json());

// Ghi nhật ký mọi request (trừ công cụ /mock/*)
app.use((req, res, next) => {
  if (!req.path.startsWith('/mock/') && req.path !== '/lms/sso/sample-users') {
    requestLog.unshift({
      at: new Date().toISOString(),
      method: req.method,
      path: req.originalUrl,
      hasKey: req.get('X-Service-Key') === SERVICE_KEY,
      body: req.path === '/lms/sso/verify' ? { ticket: '[redacted]' } : req.body,
    });
    requestLog.length = Math.min(requestLog.length, 100);
  }
  next();
});

// JD/CV có guard riêng (X-Internal-Key / JWT), không dùng khoá hệ thống ngoài.
mountJdCv(app, () => db);

// Kiểm khoá dịch vụ của hệ thống ngoài (trừ công cụ /mock/*)
app.use((req, res, next) => {
  if (req.path.startsWith('/mock/')) return next();
  if (req.get('X-Service-Key') !== SERVICE_KEY) {
    return res.status(401).json({ code: 'INVALID_SERVICE_KEY', message: 'Thiếu hoặc sai X-Service-Key' });
  }
  next();
});

// ---------- Hàm hỗ trợ ----------
const findUser = (id) => (db.users || []).find((u) => u.lmsUserId === id);
const findCourse = (id) => (db.courses || []).find((c) => c.courseId === id);
const findBatch = (id) => (db.batches || []).find((b) => b.batchId === id);
const listOf = (group, id) => ((db[group] || {})[id]) || [];   // API danh sách trả [] khi không có dữ liệu

function internshipsFor(lmsUserId) {
  const seeded = listOf('internships', lmsUserId);
  const seededBatches = new Set(seeded.map(({ batchId }) => batchId));
  const added = batchMembers
    .filter((member) => member.lmsUserId === lmsUserId && !seededBatches.has(member.batchId))
    .map((member) => findBatch(member.batchId))
    .filter(Boolean)
    .map(({ batchId, batchName, mentorEmail }) => ({
      batchId, batchName, mentorEmail: mentorEmail ?? null, finalScore: null, tasks: [],
    }));
  return [...seeded, ...added];
}

const notFound = (res, what) => res.status(404).json({ code: 'NOT_FOUND', message: `${what} không tồn tại` });
const badRequest = (res, message) => res.status(400).json({ code: 'VALIDATION_ERROR', message });
const conflict = (res, code, message) => res.status(409).json({ code, message });

const isNonEmptyString = (v) => typeof v === 'string' && v.trim() !== '';
const missingFields = (body, fields) => fields.filter((f) => !isNonEmptyString((body || {})[f]));
const isIsoDate = (v) => isNonEmptyString(v) && !Number.isNaN(Date.parse(v));

// ---------- LMS ----------

const protectedSamples = process.env.LMS_SAMPLE_PROTECTED_TICKETS === 'true';
const localSamples = process.env.LMS_SAMPLE_DEV_TICKETS === 'true'
  && !protectedSamples && !process.env.LMS_PORTAL_ORIGIN;

// X-Service-Key is checked above. Exact lookups are also needed for protected/portal exchanges.
app.get('/lms/sso/sample-users', (req, res) => {
  if (process.env.LMS_SAMPLE_ENABLED !== 'true' || !privateAddress(req.socket.remoteAddress)
      || req.get('origin') || req.get('forwarded') || req.get('x-forwarded-for') || req.get('x-forwarded-host')) {
    return res.sendStatus(404);
  }
  const { id, q = '', role = '', scenario = '', page = '0', size = '20' } = req.query;
  if (id === undefined && !localSamples) return res.sendStatus(404);
  if ([id ?? '', q, role, scenario, page, size].some(v => typeof v !== 'string' || v.length > 100)
      || !/^\d{1,6}$/.test(page) || !/^\d{1,3}$/.test(size) || +size < 1 || +size > 100) {
    return badRequest(res, 'Tham số tìm kiếm không hợp lệ');
  }
  const matches = sampleUsers().filter(user => sampleRole(user) && (id !== undefined
    ? user.lmsUserId === id
    : (!role || role === user.role)
      && user.lmsUserId.includes(q.toLowerCase())
      && (!scenario || [user.scenario].flat().some(s => typeof s === 'string'
        && s.toLowerCase().includes(scenario.toLowerCase())))));
  const offset = page * size;
  const items = matches.slice(offset, offset + Number(size))
    .map(({ lmsUserId, email, fullName, role }) => ({ lmsUserId, email, fullName, role }));
  res.set('Cache-Control', 'no-store').json({ items, total: matches.length });
});

function loginUser(id) {
  const user = findUser(id);
  if (!user) return;
  if (process.env.LMS_SAMPLE_ENABLED !== 'true') return user;
  if (legacy.has(id)) return legacy.get(id) === user.role ? user : undefined;
  return sampleRole(user) && sampleUsers().includes(user) ? user : undefined;
}

// 1. Cấp vé (giả lập bấm nút từ LMS)
app.post('/lms/sso/tickets', (req, res) => {
  if (process.env.LMS_PORTAL_ORIGIN) return res.sendStatus(404);
  const user = loginUser(req.body?.lmsUserId);
  if (!user) return notFound(res, 'lmsUserId');
  if (process.env.LMS_SAMPLE_ENABLED === 'true') {
    if (protectedSamples && req.body.protectedRole !== user.role) return notFound(res, 'lmsUserId');
    if (!legacy.has(user.lmsUserId) && !localSamples && !protectedSamples) return notFound(res, 'lmsUserId');
  }
  res.status(201).json(issueTicket(user.lmsUserId));
});

// 2. Đổi vé lấy thông tin. KHÔNG chặn vé cũ/đã dùng: backend phải tự chặn.
app.post('/lms/sso/verify', (req, res) => {
  const t = tickets.get((req.body || {}).ticket);
  if (!t) return notFound(res, 'ticket');
  const u = loginUser(t.lmsUserId);
  if (!u || u.role !== t.role) return notFound(res, 'lmsUserId');   // user bị xoá khỏi data.json sau khi cấp vé
  res.json({ lmsUserId: u.lmsUserId, email: u.email, fullName: u.fullName, role: u.role, issuedAt: t.issuedAt });
});

// 3. Hồ sơ học viên (chỉ CANDIDATE)
app.get('/lms/students/:lmsUserId', (req, res) => {
  const u = findUser(req.params.lmsUserId);
  if (!u || u.role !== 'CANDIDATE') return notFound(res, 'Học viên');
  const { lmsUserId, fullName, email, program, classCode, courseName } = u;
  res.json({ lmsUserId, fullName, email, program, classCode, courseName });
});

// 4. Kết quả môn học
app.get('/lms/students/:lmsUserId/results', (req, res) => {
  res.json(listOf('lmsResults', req.params.lmsUserId));
});

// 5. Danh sách khoá học, lọc theo mã kỹ năng: ?skill=JAVA
app.get('/lms/courses', (req, res) => {
  const courses = db.courses || [];
  const skill = typeof req.query.skill === 'string' ? req.query.skill.trim().toUpperCase() : '';
  res.json(skill ? courses.filter((c) => (c.skills || []).includes(skill)) : courses);
});

// 6. Ghi danh khoá học
app.post('/lms/enrollments', (req, res) => {
  if (store.frozen()) return frozen(res);
  const missing = missingFields(req.body, ['lmsUserId', 'courseId']);
  if (missing.length) return badRequest(res, `Thiếu trường: ${missing.join(', ')}`);
  const { lmsUserId, courseId } = req.body;
  if (!findUser(lmsUserId)) return notFound(res, 'lmsUserId');
  if (!findCourse(courseId)) return notFound(res, 'courseId');
  if (enrollments.some((e) => e.lmsUserId === lmsUserId && e.courseId === courseId)) {
    return conflict(res, 'ALREADY_ENROLLED', 'Học viên đã ghi danh khoá học này');
  }
  const enrollment = { lmsUserId, courseId, progress: 0, score: null, status: 'ENROLLED', enrolledAt: new Date().toISOString() };
  store.insert(enrollment);
  res.status(201).json(enrollment);
});

// 7. Danh sách ghi danh của một học viên
app.get('/lms/enrollments/:lmsUserId', (req, res) => {
  res.json(enrollments.filter((e) => e.lmsUserId === req.params.lmsUserId));
});

// ---------- Khảo thí ----------

// 8. Điểm thi
app.get('/exam/students/:lmsUserId/results', (req, res) => {
  res.json(listOf('examResults', req.params.lmsUserId));
});

// ---------- lms-pm ----------

// 9. Lịch sử thực tập
app.get('/pm/students/:lmsUserId/internships', (req, res) => {
  res.json(internshipsFor(req.params.lmsUserId));
});

// TT-02: danh mục đợt cho STAFF, dùng cùng service-key guard.
app.get('/pm/batches', (req, res) => {
  res.json((db.batches || []).map(({ batchId, batchName }) => ({ batchId, batchName })));
});

app.get('/pm/batches/:batchId/members', (req, res) => {
  const { batchId } = req.params;
  if (!findBatch(batchId)) return notFound(res, 'batchId');
  const members = (db.users || []).flatMap(({ lmsUserId }) =>
    internshipsFor(lmsUserId).filter((period) => period.batchId === batchId)
      .map(({ mentorEmail }) => ({ lmsUserId, mentorEmail, batchId })));
  res.json(members);
});

// 10. Thêm thành viên vào đợt thực tập
app.post('/pm/batches/:batchId/members', (req, res) => {
  if (store.frozen()) return frozen(res);
  const { batchId } = req.params;
  const missing = missingFields(req.body, ['lmsUserId']);
  if (missing.length) return badRequest(res, 'Thiếu trường: lmsUserId');
  const { lmsUserId } = req.body;
  if (!findBatch(batchId)) return notFound(res, 'batchId');
  if (!findUser(lmsUserId)) return notFound(res, 'lmsUserId');
  if (internshipsFor(lmsUserId).some((period) => period.batchId === batchId)) {
    return conflict(res, 'ALREADY_MEMBER', 'Học viên đã thuộc đợt này');
  }
  const member = { batchId, lmsUserId, addedAt: new Date().toISOString() };
  batchMembers.push(member);
  res.status(201).json(member);
});

// ---------- Rikkei Meet ----------

// 11. Tạo phòng họp
app.post('/meet/rooms', (req, res) => {
  const missing = missingFields(req.body, ['title', 'startAt', 'endAt']);
  if (missing.length) return badRequest(res, `Thiếu trường: ${missing.join(', ')}`);
  const { title, startAt, endAt } = req.body;
  if (!isIsoDate(startAt) || !isIsoDate(endAt)) return badRequest(res, 'startAt, endAt phải là thời gian ISO 8601');
  if (Date.parse(endAt) <= Date.parse(startAt)) return badRequest(res, 'endAt phải sau startAt');
  const key = req.get('Idempotency-Key');
  if (key && !/^[A-Za-z0-9_-]{1,100}$/.test(key)) return badRequest(res, 'Idempotency-Key không hợp lệ');
  const fingerprint = JSON.stringify([title, new Date(startAt).toISOString(), new Date(endAt).toISOString()]);
  if (key) {
    const existing = meetRoomKeys.find(key, fingerprint);
    if (existing === false) return conflict(res, 'IDEMPOTENCY_CONFLICT', 'Khoá đã dùng cho yêu cầu khác');
    if (existing) return res.status(200).json(existing);
  }
  const roomId = `room-${crypto.randomBytes(4).toString('hex')}`;
  const room = { roomId, roomUrl: `https://meet.rikkei.test/r/${roomId}`, title, startAt, endAt };
  meetRooms.push(room);
  meetRoomKeys.save(key, fingerprint, room);
  res.status(201).json(room);
});

// ---------- Công cụ test (không cần khoá, backend không gọi) ----------

app.post('/mock/reload', (req, res) => {
  if (store.frozen()) return frozen(res);
  const data = load();
  db = campus.merge(data);
  base = data;
  res.json({ ok: true });
});

app.get('/mock/requests', (req, res) => res.json(requestLog));

// Luật sửa một lượt ghi danh {lmsUserId, courseId, progress?, score?, status?}, dùng chung cho
// PATCH /mock/enrollments và trang chấm của giảng viên. Trả {enrollment} hoặc {error: {status, code, message}}.
function applyEnrollmentUpdate(body = {}) {
  const fail = (status, code, message) => ({ error: { status, code, message } });
  if (store.frozen()) return fail(423, 'CAMPUS_FROZEN', 'Campus đang tạm khóa ghi');
  const e = enrollments.find((x) => x.lmsUserId === body.lmsUserId && x.courseId === body.courseId);
  if (!e) return fail(404, 'NOT_FOUND', 'Lượt ghi danh không tồn tại');
  if (body.progress !== undefined && !(Number.isFinite(body.progress) && body.progress >= 0 && body.progress <= 100)) {
    return fail(400, 'VALIDATION_ERROR', 'progress phải là số từ 0 đến 100');
  }
  if (body.score !== undefined && body.score !== null && !(Number.isFinite(body.score) && body.score >= 0 && body.score <= 10)) {
    return fail(400, 'VALIDATION_ERROR', 'score phải là null hoặc số từ 0 đến 10');
  }
  if (body.status !== undefined && !ENROLLMENT_STATUSES.includes(body.status)) {
    return fail(400, 'VALIDATION_ERROR', `status phải là một trong: ${ENROLLMENT_STATUSES.join(', ')}`);
  }
  const updated = { ...e };
  for (const field of ['progress', 'score', 'status']) {
    if (body[field] !== undefined) updated[field] = body[field];
  }
  store.replace(e, updated);
  return { enrollment: updated };
}

// Sửa progress / score / status của một lượt ghi danh: {lmsUserId, courseId, progress?, score?, status?}
app.patch('/mock/enrollments', (req, res) => {
  const result = applyEnrollmentUpdate(req.body);
  if (result.error) return res.status(result.error.status).json({ code: result.error.code, message: result.error.message });
  res.json(result.enrollment);
});

// Xoá vé, ghi danh, thành viên đợt, phòng họp và nhật ký request trong bộ nhớ
app.post('/mock/reset', (req, res) => {
  if (store.frozen() || process.env.LMS_SAMPLE_ENABLED === 'true' || store.version !== 'base') return frozen(res);
  tickets.clear();
  resetPortal();
  store.clear();
  batchMembers.length = 0;
  meetRooms.length = 0;
  meetRoomKeys.reset();
  requestLog.length = 0;
  res.json({ ok: true });
});

// Đường dẫn không tồn tại → 404 JSON (đặt sau mọi route)
app.use((req, res) => {
  res.status(404).json({ code: 'ROUTE_NOT_FOUND', message: `Không có endpoint ${req.method} ${req.originalUrl}` });
});

// Xử lý lỗi chung (bắt buộc đủ 4 tham số): body JSON hỏng → 400, lỗi khác → 500
// eslint-disable-next-line no-unused-vars
app.use((err, req, res, next) => {
  if (err.type === 'entity.parse.failed') {
    return res.status(400).json({ code: 'INVALID_JSON', message: 'Body không phải JSON hợp lệ' });
  }
  if (err.type === 'entity.too.large') return res.sendStatus(413);
  console.error(err.name);
  res.status(500).json({ code: 'INTERNAL_ERROR', message: 'Lỗi không mong muốn trong mock' });
});

app.listen(PORT, () => console.log(`Mock chạy ở http://localhost:${PORT}`));
