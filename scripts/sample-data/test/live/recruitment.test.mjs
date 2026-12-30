import assert from 'node:assert/strict';
import test from 'node:test';
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { withStack } from '../support/stack.mjs';
import { cvCatalog } from '../../src/domain/profile.mjs';
import { canConfirm } from '../../src/domain/offers.mjs';
import { buildTimeline } from '../../src/domain/calendar.mjs';

test('vietnamStart', () => {
  assert.equal(canConfirm('2026-12-29T16:59:59Z', '2026-12-30'), false);
  assert.equal(canConfirm('2026-12-29T17:00:00Z', '2026-12-30'), true);
});

const kinds = ['company', 'hr', 'staff', 'job', 'candidate', 'profile', 'cv', 'application', 'interview'];
test('recruitment history', t => withStack({ group: 'all', kinds }, async ({
  pool, run, manifest, host, publish, gateway, login,
}) => {
  const sql = async (query, args) => (await pool.query(query, args)).rows;
  const check = async action => {
    const report = await run(action, action === 'verify');
    assert.equal(report.exitCode, 0, JSON.stringify(report.conflicts.slice(0, 3)));
    return report;
  };
  await check('seed');
  const apps = await sql('SELECT * FROM recruitment.applications');
  assert.equal(apps.length, 100);
  assert.deepEqual(new Set(apps.map(a => a.status)), new Set([
    'SUBMITTED','SCREENING','INTERVIEW','OFFER','HIRED','REJECTED','WITHDRAWN',
  ]));
  assert.equal((await sql('SELECT id FROM recruitment.interview_schedules')).length, 20);
  assert.deepEqual(new Set((await sql('SELECT status FROM recruitment.offers')).map(o => o.status)),
    new Set(['SENT','ACCEPTED','DECLINED','EXPIRED','REVOKED']));
  assert.ok((await sql(`SELECT r.id FROM recruitment.interview_rounds r
    JOIN recruitment.applications a ON a.id=r.application_id WHERE r.result='FAIL' AND a.status='REJECTED'`)).length);
  assert.deepEqual(await sql(`SELECT a.id FROM recruitment.applications a JOIN company.jobs j ON j.id=a.job_id
    WHERE a.created_at<=j.reviewed_at OR a.status<>(SELECT to_status FROM recruitment.application_status_history
      WHERE application_id=a.id ORDER BY created_at DESC LIMIT 1)`), []);
  assert.deepEqual(await sql(`WITH booked AS (SELECT s.*,tstzrange(t.start_at,t.end_at) AS span
    FROM recruitment.interview_schedules s JOIN recruitment.interview_slots t ON t.id=s.slot_id)
    SELECT a.id FROM booked a JOIN booked b ON a.id<>b.id AND a.span && b.span
    WHERE a.interviewer_email=b.interviewer_email OR a.candidate_id=b.candidate_id`), []);
  assert.deepEqual(await sql(`SELECT o.id FROM recruitment.offers o
    JOIN recruitment.applications a ON a.id=o.application_id
    JOIN recruitment.interview_rounds r ON r.application_id=a.id JOIN recruitment.interview_slots s ON s.round_id=r.id
    WHERE o.created_at<s.end_at OR a.created_at>=s.start_at OR r.result<>'PASS'
    OR o.response_deadline>=o.start_date::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh'`), []);
  for (const name of ['contact_requests', 'job_invitations', 'candidate_notifications']) {
    assert.ok((await sql('SELECT id FROM recruitment.' + name)).length);
  }
  for (const name of ['application_notification_outbox', 'interview_notification_outbox']) {
    assert.deepEqual(await sql('SELECT id FROM recruitment.' + name), []);
  }
  for (const a of apps) {
    const bytes = await readFile(join(host.files.recruitment_cvs, a.id + '.pdf'));
    assert.equal(bytes.subarray(0, 5).toString(), '%PDF-');
  }
  assert.equal((await check('seed')).counts.created, 0);
  await check('verify');
  await publish({ cvs: await cvCatalog(pool, manifest) });
  const timeline = buildTimeline(structuredClone(manifest.items), manifest.anchor);
  const get = key => manifest.items.find(i => i.key === key).data;
  const call = async (path, token, body, status = 200) => {
    const response = await fetch(gateway + '/api/v1/' + path, {
      method: body ? 'POST' : 'GET', body: JSON.stringify(body),
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + token },
    });
    assert.equal(response.status, status, path);
    if (response.ok) return response.json();
  };
  const hrLogin = async key => {
    const res = await fetch(gateway + '/api/v1/auth/login', {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: get(key).email, password: host.internal.password }),
    });
    assert.equal(res.status, 200);
    return (await res.json()).accessToken;
  };
  const hr = await hrLogin('demo/hr/0001');
  const own = apps.filter(a => a.company_id === get('demo/company/0001').id);
  await t.test('Kanban and monthly report', async () => {
    for (const status of new Set(own.map(a => a.status))) {
      const page = await call('recruitment/hr/applications?status=' + status, hr);
      assert.equal(page.total, own.filter(a => a.status === status).length);
    }
    const month = manifest.anchor.slice(0, 7);
    const report = await call('reports/recruitment?from=' + month + '-01&to=' + manifest.anchor, hr);
    assert.equal(report.totals.applications, own.filter(a =>
      new Date(+a.created_at + 7 * 3600000).toISOString().startsWith(month)).length);
  });
  await t.test('UT-06 keeps the selected booking and refuses the cancelled slot', async () => {
    for (const n of ['0003', '0004']) {
      const { data } = timeline.find(i => i.key === 'demo/interview/' + n);
      const candidate = await login(get('demo/candidate/' + n).lmsCode);
      const picked = await call('recruitment/me/interviews/' + data.row.round_id + '/pick', candidate.accessToken,
        { slotId: data.row.slot_id }, n === '0003' ? 200 : 409);
      if (n === '0003') assert.equal(picked.id, data.id);
      else {
        const replacement = timeline.find(i => i.key === 'demo/interviewSlot/0004/next');
        const booked = await call('recruitment/me/interviews/' + data.row.round_id + '/pick', candidate.accessToken,
          { slotId: replacement.data.id });
        assert.equal(booked.status, 'SCHEDULED');
        assert.equal(booked.slotId, replacement.data.id);
      }
    }
  });
  await t.test('UT-OFFER-01', async () => {
    const { data, dependsOn } = timeline.find(i => i.data.scenario === 'UT-OFFER-01');
    const path = 'recruitment/applications/' + data.id + '/offer';
    const sent = await call(path, hr, data.offerRequest, 201);
    const candidate = await login(get(dependsOn[0]).lmsCode);
    const accepted = await call('recruitment/me/offers/' + sent.id + '/accept', candidate.accessToken, {});
    assert.equal(accepted.status, 'ACCEPTED');
    await call(path + '/confirm-onboard', hr, {}, 409);
  });
  await t.test('UT-OFFER-02', async () => {
    const { data } = timeline.find(i => i.data.scenario === 'UT-OFFER-02');
    const path = 'recruitment/applications/' + data.id;
    await call(path, await hrLogin('testing/hr/0001'), undefined, 404);
    const confirm = () => call(path + '/offer/confirm-onboard', hr, {});
    const first = await confirm();
    assert.ok(first.confirmedAt);
    // Java returns nanoseconds on the initial call. Compare stored PostgreSQL microseconds exactly.
    const read = () => sql(`SELECT id,confirmed_at::text AS confirmed FROM recruitment.employment_records
      WHERE application_id=$1`, [data.id]);
    const records = await read();
    assert.equal(records.length, 1);
    assert.ok(records[0].confirmed);
    const second = await confirm();
    assert.equal(second.id, first.id);
    assert.deepEqual(await read(), records);
    assert.equal((await sql('SELECT $1::timestamptz = $2::timestamptz AS same',
      [records[0].confirmed, second.confirmedAt]))[0].same, true);
  });
  await t.test('duplicate and withdrawal', async () => {
    const a = own.find(row => row.status === 'SUBMITTED' && row.job_id !== get('demo/job/0004').id);
    const applicant = manifest.items.find(i => i.kind === 'candidate' && i.data.id === a.user_id);
    const { accessToken } = await login(applicant.data.lmsCode);
    await call('recruitment/jobs/' + a.job_id + '/apply', accessToken, { cvId: a.cv_id }, 409);
    const withdrawn = await call('recruitment/me/applications/' + a.id + '/withdraw', accessToken, { reason: 'Đã có việc' });
    assert.equal(withdrawn.status, 'WITHDRAWN');
  });
}));
