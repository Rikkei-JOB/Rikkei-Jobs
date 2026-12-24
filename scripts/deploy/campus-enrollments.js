// Run inside the legacy mock over loopback. Send the export only to a private file.
const fs = require('node:fs');
const assert = require('node:assert/strict');

async function request(path, method = 'GET', row) {
  const response = await fetch('http://127.0.0.1:9000' + path, {
    method,
    headers: { 'X-Service-Key': process.env.SERVICE_KEY, 'Content-Type': 'application/json' },
    body: JSON.stringify(row),
    signal: AbortSignal.timeout(10000),
  });
  if (!response.ok) throw new Error('Campus request failed');
  return response.json();
}

function grades(rows) {
  return rows.map(({ lmsUserId, courseId, progress, score, status }) =>
    JSON.stringify([lmsUserId, courseId, progress, score, status])).sort();
}

async function list() {
  const key = process.env.LMS_GRADING_KEY;
  if (!key || !process.env.SERVICE_KEY) throw new Error('Campus keys missing');
  return request('/lms-demo/grading/' + encodeURIComponent(key) + '/enrollments');
}

async function snapshot() {
  const before = await list();
  const rows = [];
  for (const id of new Set(before.map(row => row.lmsUserId))) {
    rows.push(...await request('/lms/enrollments/' + encodeURIComponent(id)));
  }
  assert.deepEqual(grades(before), grades(rows));
  assert.deepEqual(grades(await list()), grades(rows));
  process.stdout.write(JSON.stringify(rows));
}

// Only the pre-CD image needs replay. Its POST endpoint assigns a new enrollment time.
async function restore() {
  const rows = JSON.parse(fs.readFileSync('/campus/enrollments.json', 'utf8'));
  const existing = await list();
  for (const row of rows) {
    const found = existing.find(item => item.lmsUserId === row.lmsUserId && item.courseId === row.courseId);
    if (!found) await request('/lms/enrollments', 'POST', row);
    await request('/mock/enrollments', 'PATCH', row);
  }
  assert.deepEqual(grades(await list()), grades(rows));
}

const action = process.argv[2] === 'restore' ? restore : snapshot;
action().catch(() => {
  console.error('Campus LMS transfer failed. Check local API access and pause enrollment changes.');
  process.exitCode = 1;
});
