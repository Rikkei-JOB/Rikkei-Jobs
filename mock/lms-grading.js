const express = require('express');
const { createHash, timingSafeEqual } = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');

const prefix = '/lms-demo/grading';
// Khóa dạng URL an toàn, đủ dài để không đoán được; không khớp thì tắt hẳn trang chấm.
const keyFormat = /^[A-Za-z0-9_-]{16,128}$/;
const fields = ['lmsUserId', 'courseId', 'progress', 'score', 'status'];

const digest = value => createHash('sha256').update(String(value)).digest();

// Trang chấm khóa học của giảng viên LMS giả lập. Không có đăng nhập: khóa bí mật nằm trong đường dẫn.
// Phải mount TRƯỚC mountPortal (router của portal có route 404 chặn cuối) và TRƯỚC bộ ghi nhật ký
// của server.js để khóa không lọt vào /mock/requests.
function mountGrading(app, deps, config = process.env) {
  const router = express.Router();
  app.use(prefix, router);
  const key = config.LMS_GRADING_KEY;
  if (typeof key !== 'string' || !keyFormat.test(key)) {
    router.use((_req, res) => res.sendStatus(404));
    return;
  }
  const expected = digest(key);
  const html = fs.readFileSync(path.join(__dirname, 'portal', 'grading.html'), 'utf8');

  router.use((_req, res, next) => {
    res.set({
      'Cache-Control': 'no-store',
      'Referrer-Policy': 'no-referrer',
      'X-Content-Type-Options': 'nosniff',
      'X-Frame-Options': 'DENY',
      'X-Robots-Tag': 'noindex, nofollow',
      'Content-Security-Policy': "default-src 'self'; img-src 'self' data:; base-uri 'none'; frame-ancestors 'none'; form-action 'none'; object-src 'none'",
    });
    next();
  });
  // So băm của hai chuỗi để luôn cùng độ dài; khóa sai bất kỳ dạng nào đều ra 404, không ném lỗi.
  router.param('key', (req, res, next, value) => {
    if (!timingSafeEqual(digest(value), expected)) return res.sendStatus(404);
    next();
  });

  const row = e => {
    const user = deps.users().find(u => u.lmsUserId === e.lmsUserId);
    const course = deps.courses().find(c => c.courseId === e.courseId);
    return {
      lmsUserId: e.lmsUserId, studentName: user?.fullName ?? e.lmsUserId,
      courseId: e.courseId, courseName: course?.name ?? e.courseId,
      progress: e.progress, score: e.score, status: e.status,
    };
  };

  router.get('/:key', (req, res) => {
    res.type('html').send(html.replaceAll('{{BASE}}', `${prefix}/${req.params.key}`));
  });
  for (const file of ['portal.css', 'grading.css', 'grading.js']) {
    router.get('/:key/' + file, (_req, res) => res.sendFile(path.join(__dirname, 'portal', file)));
  }
  router.get('/:key/enrollments', (_req, res) => res.json(deps.enrollments().map(row)));

  // Chỉ chấp nhận POST từ chính trang này (cùng host) và dạng JSON.
  router.post('/:key/enrollments', (req, res, next) => {
    let from;
    try { from = new URL(req.get('origin')).host; } catch { return res.sendStatus(403); }
    const hosts = [req.get('x-forwarded-host'), req.get('host')].filter(Boolean);
    if (!hosts.includes(from) || !req.is('application/json')) return res.sendStatus(403);
    next();
  }, express.json({ limit: '2kb' }), (req, res) => {
    const body = req.body;
    if (!body || typeof body !== 'object' || Array.isArray(body)) {
      return res.status(400).json({ code: 'VALIDATION_ERROR', message: 'Body phải là một đối tượng JSON' });
    }
    const update = {};
    for (const f of fields) if (body[f] !== undefined) update[f] = body[f];
    // Khóa COMPLETED mà không có điểm hợp lệ thì Jobs không ghi bằng chứng kỹ năng, nên bắt buộc có điểm.
    const current = deps.enrollments().find(e => e.lmsUserId === update.lmsUserId && e.courseId === update.courseId);
    const status = update.status ?? current?.status;
    const score = update.score !== undefined ? update.score : current?.score;
    if (current && status === 'COMPLETED' && (score === null || score === undefined)) {
      return res.status(400).json({
        code: 'VALIDATION_ERROR',
        message: 'Nhập điểm từ 0 đến 10 trước khi đánh dấu hoàn thành, nếu không Rikkei Jobs không ghi nhận kỹ năng',
      });
    }
    const result = deps.update(update);
    if (result.error) return res.status(result.error.status).json({ code: result.error.code, message: result.error.message });
    res.json(row(result.enrollment));
  });

  router.use((_req, res) => res.sendStatus(404));
  // Khóa hỏng mã hóa URL hoặc lỗi lạ đều ra 404; chỉ JSON hỏng/quá lớn mới báo 400/413.
  router.use((error, _req, res, _next) => {
    if (error.type === 'entity.parse.failed') return res.sendStatus(400);
    if (error.type === 'entity.too.large') return res.sendStatus(413);
    res.sendStatus(404);
  });
}

module.exports = { mountGrading };
