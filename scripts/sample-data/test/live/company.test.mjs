import assert from 'node:assert/strict';
import test from 'node:test';
import { randomUUID } from 'node:crypto';
import { withStack } from '../support/stack.mjs';

test('versioned jobs refresh title, review, skills and views without replacing the job', () => withStack({
  kinds: ['company', 'hr', 'staff', 'job'],
}, async ({ pool, host, manifest, run }) => {
  const check = async action => {
    const report = await run(action, action === 'verify');
    assert.equal(report.exitCode, 0, JSON.stringify(report.conflicts.slice(0, 3)));
    return report;
  };
  await check('seed');
  const job = manifest.items.find(i => i.kind === 'job' && i.data.status === 'DRAFT');
  const read = async () => (await pool.query(`SELECT j.id,j.title,j.status,j.reviewed_by,j.version,
      (SELECT count(*)::int FROM company.job_views WHERE job_id=j.id) AS views,
      (SELECT array_agg(s.code::text ORDER BY s.code) FROM company.job_skills r
        JOIN profile.skills s ON s.id=r.skill_id WHERE r.job_id=j.id) AS skills
    FROM company.jobs j WHERE j.id=$1`, [job.data.id])).rows[0];
  const before = await read();
  assert.equal(before.views, 0);
  host.version = manifest.version = 'v2';
  Object.assign(job.data, { status: 'APPROVED', project: 'Điều phối kho', skills: ['JAVA', 'GIT', 'SQL'] });
  assert.ok((await check('update')).counts.byKind.job.updated > 0);
  const after = await read();
  assert.equal(after.id, before.id);
  assert.equal(after.status, 'APPROVED');
  assert.equal(after.title, job.data.position + ' – Điều phối kho');
  assert.equal(after.reviewed_by, manifest.items.find(i => i.kind === 'staff').data.id);
  assert.deepEqual(after.skills, job.data.skills.toSorted());
  assert.equal(after.views, 12);
  assert.equal(Number(after.version), Number(before.version) + 1);
  await check('verify');
  assert.equal((await check('update')).counts.updated, 0);
  assert.deepEqual(await read(), after);
  await pool.query("UPDATE company.jobs SET title='Team' WHERE id=$1", [job.data.id]);
  host.version = manifest.version = 'v3';
  const conflict = await run('update');
  assert.equal(conflict.exitCode, 3);
  assert.ok(conflict.conflicts.some(c => c.key === job.key && c.code === 'MODIFIED'));
  assert.equal((await read()).title, 'Team');
}));

test('mixPublicOnly', () => withStack({
  group: 'all', kinds: ['company', 'hr', 'staff', 'job', 'candidate', 'profile'],
}, async ({ pool, gateway, host, manifest, run }) => {
  const firstHr = manifest.items.find(i => i.kind === 'hr');
  const request = randomUUID();
  await pool.query(`INSERT INTO public.google_hr_requests(id,email,full_name,status)
    VALUES ($1,$2,'Có sẵn','PENDING')`, [request, firstHr.data.email]);
  const refused = await run('seed');
  assert.equal(refused.exitCode, 3);
  assert.ok(refused.conflicts.some(c => c.key === firstHr.key && c.code === 'REFERENCED'));
  await pool.query('DELETE FROM public.google_hr_requests WHERE id=$1', [request]);
  const seed = await run('seed');
  assert.equal(seed.exitCode, 0, JSON.stringify(seed.conflicts.slice(0, 3)));
  const query = async (sql, values) => (await pool.query(sql, values)).rows;
  const companies = await query('SELECT * FROM company.companies');
  assert.equal(companies.length, 5);
  const users = await query(`SELECT u.* FROM public.users u JOIN company.company_hr h
    ON u.id=h.user_id AND u.company_id=h.company_id WHERE u.role='HR'`);
  assert.equal(users.length, 10);
  for (const c of companies) {
    assert.equal(users.filter(u => u.company_id === c.id).length, 2);
    const logo = await fetch(gateway + '/api/v1' + c.logo_url);
    assert.equal(logo.status, 200);
    assert.equal(Buffer.from(await logo.arrayBuffer()).subarray(1, 4).toString(), 'PNG');
  }
  const jobs = await query(`SELECT j.* FROM company.jobs j JOIN company.company_branch b
    ON j.branch_id=b.id AND j.company_id=b.company_id JOIN company.job_provinces p
    ON p.job_id=j.id AND p.province_code=b.province_code
    WHERE (SELECT count(*) FROM company.job_skills WHERE job_id=j.id)=3`);
  assert.equal(jobs.length, 30);
  assert.deepEqual(new Set(jobs.map(j => j.status)), new Set(['APPROVED','CLOSED','DRAFT','PENDING']));
  assert.equal((await query(`SELECT DISTINCT date_trunc('month',viewed_at AT TIME ZONE 'Asia/Ho_Chi_Minh')
    FROM company.job_views`)).length, 12);
  assert.equal((await query("SELECT id FROM public.google_hr_requests WHERE status='PENDING'")).length, 1);
  const again = await run('seed');
  assert.equal(again.exitCode, 0, JSON.stringify(again.conflicts.slice(0, 3)));
  assert.equal(again.counts.created, 0);
  const job = jobs.find(j => j.id === manifest.items.find(i => i.key === 'demo/job/0001').data.id);
  assert.equal(job.status, 'APPROVED');
  const tokens = new Map();
  for (const user of users) {
    const response = await fetch(gateway + '/api/v1/auth/login', {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: user.email, password: host.internal.password }),
    });
    assert.equal(response.status, 200);
    const session = await response.json();
    assert.equal(session.user.companyId, user.company_id);
    tokens.set(user.id, session.accessToken);
  }
  const get = (user, path) => fetch(gateway + '/api/v1' + path, {
    headers: { Authorization: 'Bearer ' + tokens.get(user) },
  });
  const other = users.find(u => u.company_id !== job.company_id);
  const foreignHr = await get(other.id, '/staff/companies/' + job.company_id);
  assert.equal(foreignHr.status, 403);
  const path = '/jobs/' + job.id + '/candidates';
  assert.equal((await get(other.id, path)).status, 404);
  const existingPublic = randomUUID();
  const hidden = randomUUID();
  const samplePublic = manifest.items.find(i => i.kind === 'profile' && i.data.isPublic).data.id;
  const filter = 'mix' + randomUUID().replaceAll('-', '');
  await pool.query(`UPDATE profile.candidate_profiles SET headline=$1, updated_at=clock_timestamp()
    WHERE user_id=$2`, [filter, samplePublic]);
  await pool.query(`INSERT INTO profile.candidate_profiles(user_id,full_name,email,headline,visibility,consent_at,updated_at,
      program,class_code,course_name)
    VALUES ($1,'Có sẵn','existing@example.test',$3,'PUBLIC',now(),now(),'IT','A1','Java'),
      ($2,'Ẩn','hidden@example.test',$3,'PRIVATE',NULL,now(),'IT','A1','Java')`, [existingPublic, hidden, filter]);
  const { syncSearch } = await import('../../src/domain/search.mjs');
  const sync = () => syncSearch({ client: pool, internal: host.internal, env: 'local',
    scopeId: 'shared', generation: seed.generation }, job.company_id);
  const receipt = await sync();
  assert.equal(receipt.realId, job.id);
  assert.match(receipt.fingerprint, /^[0-9a-f]{64}$/);
  const results = async () => {
    const response = await get(job.created_by, path + '?q=' + filter);
    assert.equal(response.status, 200);
    const { items } = await response.json();
    assert.ok(items.every(card => !('email' in card) && !('phone' in card)));
    return items.map(card => card.userId);
  };
  const contact = await get(job.created_by, '/candidates/' + samplePublic + '/contact-access');
  assert.equal(contact.status, 200);
  assert.equal((await contact.json()).canSeeContact, false);
  const ids = await results();
  assert.deepEqual(ids.sort(), [existingPublic, samplePublic].sort());
  await pool.query(`UPDATE profile.candidate_profiles SET visibility='PRIVATE',updated_at=clock_timestamp()
    WHERE user_id=$1`, [samplePublic]);
  await sync();
  await sync();
  assert.deepEqual(await results(), [existingPublic]);
  assert.equal((await query('SELECT * FROM company.candidate_index WHERE user_id=ANY($1)', [[hidden, samplePublic]])).length, 0);
  assert.equal((await query('SELECT * FROM company.match_scores WHERE job_id=$1 AND user_id=$2 AND NOT stale',
    [job.id, existingPublic])).length, 1);
  await pool.query(`INSERT INTO company.shortlists(id,job_id,user_id,created_by,created_at)
    VALUES ($1,$2,$3,$4,now())`, [randomUUID(), job.id, existingPublic, job.created_by]);
  const clean = await run('clean');
  assert.equal(clean.exitCode, 3);
  assert.ok(clean.conflicts.some(c => c.key === manifest.items.find(i => i.data.jobId === job.id).key &&
    c.code === 'REFERENCED'));
  assert.equal((await query('SELECT id FROM company.shortlists WHERE job_id=$1', [job.id])).length, 1);
}));
