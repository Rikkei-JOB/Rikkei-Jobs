const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const open = require('../lms-state');

test('LMS keeps grades after a container restart and fails closed on missing data', t => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'campus-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const file = path.join(dir, 'enrollments.json');
  assert.throws(() => open(file));
  fs.writeFileSync(file, '[]');
  const db = open(file);
  db.insert({ courseId: 'js', score: null });
  const restarted = open(file);
  restarted.replace(restarted.rows[0], { courseId: 'js', score: 9 });
  assert.deepEqual(open(file).rows, [{ courseId: 'js', score: 9 }]);
  // Failure to commit must not change the visible data or the last good snapshot.
  fs.mkdirSync(file + '.tmp');
  assert.throws(() => restarted.clear());
  assert.deepEqual(restarted.rows, [{ courseId: 'js', score: 9 }]);
  assert.deepEqual(open(file).rows, restarted.rows);
  fs.rmdirSync(file + '.tmp');
  restarted.clear();
  assert.deepEqual(open(file).rows, []);
  fs.writeFileSync(file, '{}');
  assert.throws(() => open(file));
});
