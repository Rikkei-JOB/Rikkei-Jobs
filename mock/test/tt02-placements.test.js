const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const net = require('node:net');
let child, base;
before(async () => {
  const server = net.createServer();
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const port = server.address().port;
  await new Promise(resolve => server.close(resolve));
  base = `http://127.0.0.1:${port}`;
  child = spawn(process.execPath, ['server.js'], {
    cwd: require('node:path').resolve(__dirname, '..'), windowsHide: true,
    env: { ...process.env, PORT: String(port), SERVICE_KEY: 'tt02-key' },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  await new Promise((resolve, reject) => {
    child.stdout.once('data', resolve);
    child.once('error', reject);
    child.once('exit', code => reject(new Error(`mock exit ${code}`)));
  });
});
after(() => child?.kill());
test('batch catalog requires service key and exposes selectable IOC IDs', async () => {
  assert.equal((await fetch(`${base}/pm/batches`)).status, 401);
  const response = await fetch(`${base}/pm/batches`, { headers: { 'X-Service-Key': 'tt02-key' } });
  assert.equal(response.status, 200);
  const batches = await response.json();
  assert.ok(batches.some(b => b.batchId === 'IOC-JB-2026-09' && b.batchName));
  assert.equal(new Set(batches.map(b => b.batchId)).size, batches.length);
});
test('membership receives exact batch and LMS IDs and rejects duplicates', async () => {
  const add = (batchId, lmsUserId) => fetch(`${base}/pm/batches/${batchId}/members`, {
    method: 'POST', headers: { 'X-Service-Key': 'tt02-key', 'Content-Type': 'application/json' },
    body: JSON.stringify({ lmsUserId }),
  });
  const response = await add('IOC-JB-2026-09', 'lms-sv-002');
  assert.equal(response.status, 201);
  const member = await response.json();
  assert.equal(member.batchId, 'IOC-JB-2026-09');
  assert.equal(member.lmsUserId, 'lms-sv-002');
  const headers = { 'X-Service-Key': 'tt02-key' };
  const historyUrl = `${base}/pm/students/lms-sv-002/internships`;
  const history = await fetch(historyUrl, { headers });
  assert.deepEqual(await history.json(), [{
    batchId: 'IOC-JB-2026-09', batchName: 'IOC Java Backend 09/2026',
    mentorEmail: 'mentor1@rikkeijobs.test', finalScore: null, tasks: [],
  }]);
  const roster = await fetch(`${base}/pm/batches/IOC-JB-2026-09/members`, { headers });
  assert.deepEqual((await roster.json()).map(({ lmsUserId }) => lmsUserId), ['lms-sv-001', 'lms-sv-002']);
  const duplicate = await add('IOC-JB-2026-09', 'lms-sv-002');
  assert.equal(duplicate.status, 409);
  assert.equal((await duplicate.json()).code, 'ALREADY_MEMBER');
  assert.equal((await add('missing', 'lms-sv-002')).status, 404);
  assert.equal((await add('IOC-JB-2026-09', 'missing')).status, 404);
  await fetch(`${base}/mock/reset`, { method: 'POST' });
  assert.deepEqual(await (await fetch(historyUrl, { headers })).json(), []);
});
