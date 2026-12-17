import assert from 'node:assert/strict';

assert.equal(process.env.TT04_LIVE, '1', 'Run against a fresh isolated demo stack with TT04_LIVE=1');

const api = process.env.TT04_API_URL || 'http://localhost:8080/api/v1';
const pm = process.env.MOCK_PM_URL || 'http://localhost:9000';
const pmKey = process.env.MOCK_PM_SERVICE_KEY || process.env.SERVICE_KEY || 'dev-key';
const issueKey = process.env.PM_EVALUATION_SERVICE_KEY || process.env.SERVICE_KEY || 'dev-key';
const batchId = 'IOC-JB-2026-09';
const jobId = '82000000-0000-0000-0000-000000000001';
const lmsUserId = 'lms-sv-002';

async function request(base, path, { method = 'GET', headers = {}, data, status = 200 } = {}) {
  const response = await fetch(base + path, {
    method,
    headers: data === undefined ? headers : { ...headers, 'Content-Type': 'application/json' },
    body: data === undefined ? undefined : JSON.stringify(data),
    signal: AbortSignal.timeout(20_000),
  });
  const body = await response.json().catch(() => null);
  assert.equal(response.status, status, `${method} ${path} (${body?.code ?? 'no error code'})`);
  return body;
}

const bearer = (accessToken) => ({ Authorization: `Bearer ${accessToken}` });
const pmHeaders = { 'X-Service-Key': pmKey };
const history = () => request(pm, `/pm/students/${lmsUserId}/internships`, { headers: pmHeaders });
assert.ok(!(await history()).some((period) => period.batchId === batchId), 'Candidate already in PM batch');

const { ticket } = await request(pm, '/lms/sso/tickets', {
  method: 'POST', headers: pmHeaders, data: { lmsUserId: 'lms-st-001' }, status: 201,
});
const staff = bearer((await request(api, '/auth/sso', { method: 'POST', data: { ticket } })).accessToken);
const hr = bearer((await request(api, '/auth/login', {
  method: 'POST', data: { email: 'hr1@rikkeijobs.test', password: 'Test@123' },
})).accessToken);
const waiting = await request(api, `/staff/internship-demands/${jobId}/candidates`, { headers: staff });
const candidate = waiting.items.find(({ applicationId }) => applicationId === '83000000-0000-0000-0000-000000000002');
assert.ok(candidate, 'Seed the waiting candidate using scripts/tt02/seed.sql');

const { userId } = candidate;
const placement = await request(api, '/staff/internship-placements', {
  method: 'POST', headers: staff, data: { jobId, userId, batchId }, status: 201,
});
assert.equal(placement.status, 'PLACED');
assert.equal((await history()).find((period) => period.batchId === batchId)?.tasks.length, 0);

const hrIntern = async () => {
  const list = await request(api, '/companies/me/interns', { headers: hr });
  const intern = list.items.find(({ id }) => id === placement.id);
  assert.ok(intern, 'HR can see the newly placed applicant');
  return intern;
};
let intern = await hrIntern();
assert.equal(intern.progressStatus, 'NOT_SYNCED');
assert.equal(intern.acceptedTaskCount, null);
const sync = await request(api, `/staff/sync/${userId}`, { method: 'POST', headers: staff });
assert.equal(sync.status, 'SUCCESS', sync.error);
intern = await hrIntern();
assert.equal(intern.progressStatus, 'AVAILABLE');
assert.equal(intern.acceptedTaskCount, 0);

const roster = await request(pm, `/pm/batches/${batchId}/members`, { headers: pmHeaders });
const assignment = roster.find((member) => member.lmsUserId === lmsUserId);
assert.ok(assignment?.mentorEmail, 'The roster contains the new member and assigned mentor');
const { url } = await request(api, '/integrations/pm/evaluation-links', {
  method: 'POST', headers: { 'X-Service-Key': issueKey }, data: assignment,
});
const token = new URL(url).pathname.split('/').at(-1);
const redeem = () => request(api, '/evaluate/redeem', { method: 'POST', data: { token } });
const session = await redeem();
assert.equal(session.batchCode, batchId);
assert.equal(session.status, 'DRAFT');
const headers = bearer(session.accessToken);
const evaluationPath = `/evaluations/${session.evaluationId}`;
const draft = await request(api, evaluationPath, { headers });
assert.equal(draft.userId, userId);
assert.ok(draft.criteria.length > 0, 'Configured assessment template has criteria');
const overallComment = 'Hoàn thành đánh giá trong luồng kiểm thử IOC.';
await request(api, evaluationPath, {
  method: 'PUT', headers,
  data: { overallComment, scores: draft.criteria.map(({ criterionId }) => ({ criterionId, score: 85 })) },
});
const submitted = await request(api, evaluationPath + '/submit', { method: 'POST', headers });
assert.equal(submitted.status, 'SUBMITTED');
assert.equal((await redeem()).status, 'SUBMITTED');
const detail = await request(api, `/companies/me/interns/${userId}`, { headers: hr });
assert.equal(detail.progress.mentorFeedback.items[0].overallComment, overallComment);
console.log('PASS placement → PM roster → sync → HR progress → mentor submission → HR feedback');
