import assert from 'node:assert/strict';
import test from 'node:test';
import { withStack } from '../support/stack.mjs';
import { internshipCatalog } from '../../src/campus.mjs';
import { issueEvaluation } from '../../src/domain/internships.mjs';

test('expiredEvaluation and simulated AI', () => withStack({ group: 'demo' }, async ({
  pool, host, manifest, run, publish, login, gateway,
}) => {
  // One hired intern, the matching employer and a second account for access checks.
  manifest.items = manifest.items.filter(i => ['company','staff','mentor','course','hr'].includes(i.kind) ||
    (['application','interview'].includes(i.kind) ? i.key.endsWith('/0002') : Number(i.key.slice(-4)) <= 2));
  const sql = async (query, args) => (await pool.query(query, args)).rows;
  const check = async action => {
    const report = await run(action, action === 'verify');
    assert.equal(report.exitCode, 0, JSON.stringify(report.conflicts.slice(0, 4)));
    return report;
  };
  const legacy = async () => {
    const res = await fetch(host.internal.urls.mock + '/pm/students/lms-sv-001/internships',
      { headers: { 'X-Service-Key': host.internal.lmsKey } });
    assert.equal(res.status, 200);
    return res.json();
  };
  const outside = await legacy();
  const baseline = await sql('SELECT * FROM ai.ai_config');
  await check('seed');
  assert.equal((await check('seed')).counts.created, 0);
  host.version = manifest.version = 'v2';
  manifest.items.find(i => i.key === 'demo/job/0002').data.title = 'Thực tập giao diện React';
  await check('update');
  assert.deepEqual(await sql('SELECT job_title FROM ai.interview_practices'), [{ job_title: 'Thực tập giao diện React' }]);
  await check('verify');
  await check('clean');
  await check('seed');
  assert.deepEqual(await sql('SELECT * FROM ai.ai_config'), baseline);
  const catalog = await internshipCatalog(pool, manifest);
  await publish(catalog);
  assert.deepEqual(await legacy(), outside);
  const data = key => manifest.items.find(i => i.key === key).data;
  const { id, lmsCode, email: rawEmail } = data('demo/candidate/0002');
  const [{ batchId, mentorEmail }] = catalog.internships[lmsCode];
  const { accessToken } = await login(lmsCode);
  const request = (path, auth, body, method = body ? 'POST' : 'GET') => fetch(gateway + '/api/v1/' + path, {
    method, body: JSON.stringify(body),
    headers: { 'Content-Type': 'application/json', ...auth && { Authorization: 'Bearer ' + auth } },
  });
  const matches = await request('jobs/matches/me?limit=10', accessToken);
  assert.equal(matches.status, 200);
  const [rec] = await sql('SELECT * FROM ai.job_recommendations WHERE user_id=$1', [id]);
  const match = (await matches.json()).find(m => m.jobId === rec.job_id);
  assert.equal(rec.score, match.score);
  assert.equal(rec.fingerprint, match.fingerprint);
  const drafts = await request('cvs/' + data('demo/cv/0002').id + '/ai-drafts', accessToken);
  assert.equal(drafts.status, 200);
  const [summary] = await drafts.json();
  assert.equal(summary.jobId, rec.job_id);
  assert.match(summary.output, /REACTJS/);
  const issue = () => issueEvaluation(host.internal, { lmsUserId: lmsCode, batchId, mentorEmail });
  const expired = await issue();
  assert.equal((await sql('UPDATE assessment.evaluation_links SET expires_at=now()-interval \'1 minute\' WHERE user_id=$1 RETURNING id', [id])).length, 1);
  const response = await request('evaluate/redeem', null, { token: expired });
  const accepted = response.ok;
  assert.equal(accepted, false);
  assert.equal(response.status, 410);
  const token = await issue();
  assert.equal((await request('evaluate/redeem', accessToken, { token })).status, 409);
  const valid = await request('evaluate/redeem', null, { token });
  assert.equal(valid.status, 200);
  const form = await valid.json();
  assert.equal(form.batchCode, batchId);
  assert.equal((await sql('SELECT id FROM assessment.evaluations WHERE id=$1 AND user_id=$2 AND mentor_id=$3',
    [form.evaluationId, id, data('demo/mentor/0001').id])).length, 1);
  const path = 'evaluations/' + form.evaluationId;
  const draft = await request(path, form.accessToken);
  assert.equal(draft.status, 200);
  const { criteria } = await draft.json();
  const overallComment = 'Hoàn thành giao diện đúng yêu cầu.';
  assert.ok(criteria.length > 0);
  const scores = criteria.map(({ criterionId }) => ({ criterionId, score: 88 }));
  assert.equal((await request(path, form.accessToken, { overallComment, scores }, 'PUT')).status, 200);
  assert.equal((await request(path + '/submit', form.accessToken, {})).status, 200);
  const staff = await login(data('shared/staff/0001').lmsCode);
  const sync = await request('staff/sync/' + id, staff.accessToken, {});
  assert.equal(sync.status, 200);
  assert.equal((await sync.json()).status, 'SUCCESS');
  const hrLogin = await request('auth/login', null, {
    email: data('demo/hr/0001').email, password: host.internal.password,
  });
  assert.equal(hrLogin.status, 200);
  const { accessToken: hr } = await hrLogin.json();
  const detail = await request('companies/me/interns/' + id, hr);
  assert.equal(detail.status, 200);
  const intern = await detail.json();
  assert.equal(intern.batchId, batchId);
  assert.deepEqual(intern.progress.summary, { acceptedTaskCount: 1, provisionalScore: 8 });
  assert.equal(intern.progress.mentorFeedback.items[0].overallComment, overallComment);
  assert.equal((await request('companies/me/interns/' + data('demo/candidate/0001').id, hr)).status, 404);
  assert.equal((await request('admin/ai-logs', accessToken)).status, 403);
  const [{ conversation }] = await sql(`SELECT id AS conversation FROM ai.chat_conversations WHERE user_id=$1 AND mode='CAREER'`, [id]);
  const practice = await sql(`SELECT p.id FROM ai.interview_practices p
    JOIN company.jobs j ON j.id=p.job_id AND j.title=p.job_title
    JOIN ai.job_recommendations r ON r.job_id=p.job_id AND r.user_id=p.user_id
    JOIN ai.ai_drafts d ON d.target_job_id=r.job_id AND d.user_id=r.user_id
    JOIN profile.cvs c ON c.id=d.cv_id AND c.user_id=d.user_id
    JOIN ai.practice_questions q ON q.practice_id=p.id WHERE p.user_id=$1`, [id]);
  assert.equal(practice.length, 5);
  const quiz = await request('me/interview-practices/' + practice[0].id, accessToken);
  assert.equal(quiz.status, 200);
  assert.equal((await quiz.json()).questions.length, 5);
  const chat = () => request('me/conversations/' + conversation + '/messages', accessToken, { content: 'CV ' + rawEmail });
  assert.equal((await chat()).status, 200);
  // Override only in the disposable test database after seeding.
  await sql('UPDATE ai.ai_config SET daily_limit_per_user=1');
  assert.equal((await chat()).status, 429);
  await sql('UPDATE ai.ai_config SET enabled=false');
  assert.equal((await chat()).status, 503);
  const logs = await sql('SELECT * FROM ai.ai_logs WHERE user_id=$1', [id]);
  const realProviderCalls = logs.filter(l => l.status !== 'BLOCKED' && l.provider !== 'MOCK').length;
  const maskedLog = logs.map(l => l.prompt_masked).join(' ');
  assert.equal(realProviderCalls, 0);
  assert.equal(maskedLog.includes(rawEmail), false);
  assert.match(maskedLog, /\[EMAIL\]/);
  assert.equal(logs.filter(l => l.status === 'BLOCKED').length, 2);
  assert.equal(logs.filter(l => l.status === 'OK').length, 5);
  assert.deepEqual(await sql('SELECT count FROM ai.ai_usage WHERE user_id=$1 ORDER BY usage_date', [id]),
    [{ count: 4 }, { count: 1 }]);
  assert.deepEqual(await sql(`SELECT usage_date FROM ai.ai_usage u WHERE u.count<>(SELECT count(*) FROM ai.ai_logs l
    WHERE l.user_id=u.user_id AND (l.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date=u.usage_date AND status<>'BLOCKED')`), []);
  assert.notEqual((await run('clean')).exitCode, 0);
}));
