import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import test from 'node:test';
import bcrypt from 'bcryptjs';
import { buildManifest } from '../../src/manifest.mjs';
import { main } from '../../src/cli.mjs';
import { withStack } from '../support/stack.mjs';

test('the incomplete CLI cannot apply to an external target', async t => {
  t.mock.method(console, 'log', () => {});
  const actor = { subject: 'operator', environments: ['local'], permissions: ['write:shared'] };
  const execute = t.mock.fn();
  assert.equal(await main(['seed', '--env=local', '--apply'], actor, execute), 4);
  assert.equal(execute.mock.callCount(), 0);
});

test('loginTwice', () => withStack({ kinds: ['candidate', 'mentor', 'staff'] }, async stack => {
  const { pool, manifest, run, login, publish, campus } = stack;
  const all = buildManifest({ group: 'all', scope: 'shared', action: 'seed', size: 'full' }, manifest);
  const ids = new Set(all.items.map(item => item.kind + item.data.id));
  assert.equal(ids.size, all.items.length);
  const users = new Map(all.items.filter(i => i.kind === 'candidate').map(i => [i.key, i.data.id]));
  for (const profile of all.items.filter(i => i.kind === 'profile')) {
    assert.equal(profile.data.id, users.get(profile.dependsOn[0]));
  }
  const skills = new Set((await pool.query('SELECT code FROM profile.skills')).rows.map(row => row.code));
  const positions = new Set((await pool.query('SELECT code FROM learning.target_positions')).rows.map(row => row.code));
  for (const kind of ['candidate', 'profile', 'cv', 'job']) {
    const members = all.items.filter(item => item.kind === kind);
    assert.equal(new Set(members.map(item => item.data.position)).size, 10);
    for (const { data } of members) {
      assert.ok(data.skills.every(code => skills.has(code)));
      assert.ok(!data.targetPosition || positions.has(data.targetPosition));
      assert.ok(data.jd.includes(data.position) && data.jd.includes(data.project) && data.jd.includes(data.level));
      assert.ok(data.salaryMax > data.salaryMin);
    }
  }
  const baseline = JSON.parse(await campus.snapshotCampus()).catalog.users;
  assert.equal(baseline.length, 6);
  assert.equal((await pool.query('SELECT id FROM public.users')).rowCount, 0);
  const legacy = await login(baseline[0].lmsUserId);
  const candidate = manifest.items.find(item => item.kind === 'candidate');
  const { email, lmsCode } = candidate.data;
  const other = randomUUID();
  await pool.query("INSERT INTO public.users(id,email,full_name,role) VALUES ($1,$2,'Team','CANDIDATE')",
    [other, email]);
  candidate.data.email = email.toUpperCase();
  const collision = await run('seed');
  assert.equal(collision.exitCode, 3, JSON.stringify(collision.conflicts));
  assert.ok(collision.conflicts.some(f => f.key === candidate.key && f.code === 'UNOWNED'));
  assert.equal((await pool.query('SELECT id FROM public.users')).rowCount, 2);
  candidate.data.email = email;
  await pool.query('DELETE FROM public.users WHERE id=$1', [other]);

  const seeded = await run('seed');
  assert.equal(seeded.exitCode, 0, JSON.stringify(seeded.conflicts));
  assert.equal(seeded.counts.created, 12);
  const repeated = await run('seed');
  assert.equal(repeated.exitCode, 0);
  assert.equal(repeated.counts.created, 0);
  assert.equal(repeated.counts.preserved, 12);
  const review = randomUUID();
  await pool.query(`INSERT INTO public.google_hr_requests(id,email,full_name,status,reviewed_by)
    VALUES ($1,'outside@example.test','Team','PENDING',$2)`, [review, candidate.data.id]);
  const protectedReview = await run('clean');
  assert.ok(protectedReview.conflicts.some(f => f.key === candidate.key && f.code === 'REFERENCED'));
  await pool.query('DELETE FROM public.google_hr_requests WHERE id=$1', [review]);
  await assert.rejects(login(lmsCode), /SSO/);
  await publish();
  assert.deepEqual(JSON.parse(await campus.snapshotCampus()).catalog.users.slice(0, 6), baseline);
  assert.equal((await login(baseline[0].lmsUserId)).userId, legacy.userId);
  const { rows } = await pool.query('SELECT * FROM public.users WHERE id<>$1', [legacy.userId]);
  const newAdmins = rows.filter(row => row.role === 'ADMIN').length;
  assert.equal(newAdmins, 0);
  assert.equal(rows.length, 12);
  for (const item of manifest.items) {
    const row = rows.find(user => user.lms_user_id === item.data.lmsCode);
    assert.equal(row.id, item.data.id);
    assert.equal(row.email, item.data.email);
    assert.equal(row.role, item.kind.toUpperCase());
    assert.equal(row.status, 'ACTIVE');
    assert.equal(row.locked_at, null);
    assert.equal(row.full_name, item.data.fullName);
    const first = await login(row.lms_user_id);
    const second = await login(row.lms_user_id);
    assert.equal(first.userId, row.id);
    assert.equal(second.userId, first.userId);
    assert.equal(second.user.role, row.role);
  }
  assert.equal(await bcrypt.compare(stack.host.internal.password, rows[0].password_hash), true);
  assert.equal((await pool.query('SELECT id FROM public.users')).rowCount, 13);
  const referenced = await run('clean');
  assert.equal(referenced.exitCode, 3);
  assert.ok(referenced.conflicts.some(f => f.code === 'REFERENCED'));
  await pool.query("UPDATE public.users SET status='LOCKED',locked_at=now() WHERE email=$1", [email]);
  await assert.rejects(login(lmsCode), /SSO_403/);
  const blocked = await run('seed');
  assert.ok(blocked.conflicts.some(f => f.key === candidate.key && f.code === 'MODIFIED'));
  assert.equal((await pool.query('SELECT status FROM public.users WHERE email=$1', [email])).rows[0].status, 'LOCKED');
}));
