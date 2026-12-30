import assert from 'node:assert/strict';
import test from 'node:test';
import { withStack } from '../support/stack.mjs';
import { learningCatalog } from '../../src/campus.mjs';
import { verifyEvidence } from '../../src/domain/assessment.mjs';

const kinds = ['candidate', 'profile', 'mentor', 'staff', 'course'];
test('full course catalog', () => withStack({ kinds: ['mentor', 'staff', 'course'], group: 'all', size: 'full' },
  async ({ run, pool, manifest, publish }) => {
    assert.equal((await run('seed')).exitCode, 0);
    const { courses, rows } = await learningCatalog(pool, manifest);
    const ownedCourseCount = courses.length;
    assert.equal(ownedCourseCount, 30);
    await publish({ courses }, rows);
  }));

test('gradeOnce', () => withStack({ kinds, group: 'all' }, async ({
  pool, host, run, manifest, publish, urls, login, gateway,
}) => {
  // Exercise the entire compact course quota with a focused set of learners on both tracks.
  manifest.items = manifest.items.filter(i => !['candidate', 'profile'].includes(i.kind) ||
    ['0001', '0002', '0011', '0012'].includes(i.key.slice(-4)));
  const sql = async (query, args) => (await pool.query(query, args)).rows;
  const mappings = () => sql('SELECT * FROM learning.skill_course_mappings ORDER BY id');
  const baseline = await mappings();
  const headers = { 'Content-Type': 'application/json', 'X-Service-Key': host.internal.lmsKey };
  const legacy = await fetch(urls.mock + '/lms/enrollments', { method: 'POST',
    headers,
    body: JSON.stringify({ lmsUserId: 'lms-sv-001', courseId: 'LMS-C-JAVA-02' }) });
  assert.equal(legacy.status, 201);
  const outside = await legacy.json();
  const weights = await sql('SELECT * FROM profile.score_weights ORDER BY source');
  const check = async action => {
    const report = await run(action, action === 'verify');
    assert.equal(report.exitCode, 0, JSON.stringify(report.conflicts.slice(0, 4)));
    return report;
  };
  await check('seed');
  assert.equal((await check('seed')).counts.created, 0);
  host.version = manifest.version = 'v2';
  await check('update');
  await check('verify');
  await check('clean');
  assert.deepEqual(await mappings(), baseline);
  for (const table of ['assessment.evaluations', 'learning.enrollments', 'profile.user_badges']) {
    assert.deepEqual(await sql('SELECT id FROM ' + table), []);
  }
  await check('seed');
  const observed = await sql(`SELECT p.id FROM learning.learning_paths p
    JOIN learning.learning_path_steps s ON s.path_id=p.id
    JOIN learning.enrollments e ON e.user_id=p.user_id AND s.lms_course_id=e.lms_course_id
    JOIN learning.gap_results g ON g.user_id=p.user_id AND g.skill_id=s.skill_id
    WHERE e.skill_id=s.skill_id AND ((s.status='DONE' AND s.done_at=e.completed_at)
      OR (s.status='DOING' AND e.status<>'COMPLETED' AND g.gap>0))`);
  assert.equal(observed.length, 10);
  await check('verify');
  const { courses, rows } = await learningCatalog(pool, manifest);
  assert.equal(courses.length, 10);
  assert.ok(rows.some(row => row.status === 'COMPLETED'));
  await publish({ courses }, rows);
  const data = key => manifest.items.find(i => i.key === key).data;
  const api = async key => {
    const { accessToken } = await login(data(key).lmsCode);
    return async (path, method = 'GET') => {
      const res = await fetch(gateway + '/api/v1/' + path, {
        method, headers: { Authorization: 'Bearer ' + accessToken },
      });
      assert.equal(res.status, 200, path);
      return res.json();
    };
  };
  const key = 'demo/candidate/0001';
  const high = await api(key);
  const low = await api('testing/candidate/0011');
  const staff = await api('shared/staff/0001');
  assert.match(JSON.stringify(await high('profiles/me/badges')), /JAVA_PROFICIENT/);
  assert.doesNotMatch(JSON.stringify(await low('profiles/me/badges')), /JAVA_PROFICIENT/);
  const template = await high('me/self-assessment/template');
  assert.ok(template.skills.some(s => s.code === 'JAVA'));
  const comparison = (await high('me/skill-comparison')).find(i => i.skill.code === 'JAVA');
  assert.equal(comparison.self, 76);
  assert.equal(comparison.measured, 95.111111);
  assert.equal(comparison.flag, 'UNDER');
  assert.ok((await low('me/skill-comparison')).find(i => i.skill.code === 'JAVA').measured < 85);
  const user = data(key).id;
  assert.deepEqual(await verifyEvidence({ client: pool }, user), []);
  const row = rows.find(r => r.lmsUserId === data(key).lmsCode);
  const course = row.courseId;
  const gap = (await high('me/course-suggestions')).items.find(i => i.skill.code === 'OOP');
  assert.ok(gap.gap > 0 && gap.courses.some(c => c.lmsCourseId === course));
  const report = await staff('staff/upskilling?classCode=IT-0001');
  const learner = report.items.find(i => i.candidate.userId === user);
  assert.equal(learner.classCode, 'IT-0001');
  assert.equal(learner.enrollments[0].progress, row.progress);
  const campus = await fetch(urls.mock + '/lms/enrollments/' + row.lmsUserId, { headers });
  assert.deepEqual(await campus.json(), [row]);
  const evidence = async (id, code) => sql(`SELECT e.score::float AS score FROM profile.skill_evidences e
    JOIN learning.enrollments l ON e.user_id=l.user_id AND e.source_ref='DT02:'||l.id
    WHERE e.user_id=$1 AND l.lms_course_id=$2 AND e.source='LMS' AND e.skill_id=l.skill_id`,
  [id, code]);
  assert.deepEqual(await evidence(user, course), []);
  const grade = await fetch(urls.mock + '/mock/enrollments', { method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ...row, progress: 100, score: 9.2, status: 'COMPLETED' }) });
  assert.equal(grade.status, 200);
  for (let i = 0; i < 2; i++) await high('me/enrollments/refresh', 'POST');
  assert.deepEqual(await evidence(user, course), [{ score: 92 }]);
  assert.deepEqual(await sql(`SELECT status,progress,score::int FROM learning.enrollments
    WHERE user_id=$1 AND lms_course_id=$2`, [user, course]), [{ status: 'COMPLETED', progress: 100, score: 92 }]);
  assert.notEqual((await run('seed')).exitCode, 0);
  assert.deepEqual(await evidence(user, course), [{ score: 92 }]);
  assert.deepEqual((await mappings()).filter(m => baseline.some(b => b.id === m.id)), baseline);
  assert.deepEqual(await sql('SELECT * FROM profile.score_weights ORDER BY source'), weights);
  const saved = await fetch(urls.mock + '/lms/enrollments/lms-sv-001', { headers });
  assert.deepEqual(await saved.json(), [outside]);
}));
