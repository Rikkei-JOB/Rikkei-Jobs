import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { readFile, writeFile, unlink } from 'node:fs/promises';
import { join } from 'node:path';
import test from 'node:test';
import { getDocument } from 'pdfjs-dist/legacy/build/pdf.mjs';
import { PNG } from 'pngjs';
import { withStack } from '../support/stack.mjs';

async function extract(pdf) {
  const task = getDocument({ data: Uint8Array.from(pdf), useSystemFonts: false });
  try {
    const doc = await task.promise;
    const content = await (await doc.getPage(1)).getTextContent();
    return content.items.map(i => i.str).join('').replace(/\s+/g, '');
  } finally {
    await task.destroy();
  }
}

test('freezeCv', () => withStack({ kinds: ['candidate', 'profile', 'cv', 'mentor', 'staff'] }, async stack => {
  const { pool, host, urls, gateway, manifest, login, publish, run } = stack;
  const profiles = manifest.items.filter(item => item.kind === 'profile');
  const [first, second] = manifest.items.filter(item => item.kind === 'cv');
  const [owner, other] = manifest.items.filter(item => item.kind === 'candidate');
  const [a, b] = [first.data.id, second.data.id];
  const check = async action => {
    const report = await run(action);
    assert.equal(report.exitCode, 0, JSON.stringify(report.conflicts));
    return report;
  };
  await check('seed');
  const { rows } = await pool.query('SELECT * FROM profile.cvs');
  assert.equal(rows.length, profiles.length);
  assert.equal((await check('seed')).counts.created, 0);
  assert.equal((await pool.query('SELECT * FROM profile.work_profiles')).rowCount, 2);

  const { assets } = await import('../../src/assets.mjs');
  const { cvCatalog } = await import('../../src/domain/profile.mjs');
  const { renderPdf, storeSnapshot } = assets(host);
  const pdfA = await renderPdf(owner.data.id, a);
  const pdfB = await renderPdf(other.data.id, b);
  assert.notDeepEqual(pdfA, pdfB);
  const endpoint = '/internal/samples/owners/' + other.data.id + '/cvs/' + a + '/pdf';
  const wrongOwner = await fetch(urls['profile-service'] + endpoint, { headers: { 'X-Internal-Key': host.internal.key } });
  assert.equal(wrongOwner.status, 404);
  assert.equal((await fetch(urls['profile-service'] + endpoint)).status, 401);
  assert.ok([401,403,404].includes((await fetch(gateway + '/api/v1' + endpoint)).status));
  const catalog = await cvCatalog(pool, manifest);
  for (const profile of profiles) {
    const { id, isPublic, incomplete, fullName, position } = profile.data;
    const { rows: [row] } = await pool.query(`
      SELECT p.*, f.id AS file, f.size_bytes, v.user_id AS visible,
        (SELECT count(*)::int FROM profile.languages WHERE user_id=p.user_id) AS languages,
        (SELECT count(*)::int FROM profile.educations WHERE user_id=p.user_id) AS educations,
        (SELECT count(*)::int FROM profile.skill_scores WHERE user_id=p.user_id) AS skills
      FROM profile.candidate_profiles p JOIN profile.uploaded_files f USING(user_id)
      LEFT JOIN profile.public_candidate_ids v USING(user_id) WHERE p.user_id=$1`, [id]);
    assert.equal(row.full_name, fullName);
    assert.equal(!!row.visible, isPublic);
    assert.equal(row.languages, incomplete ? 0 : 1);
    assert.equal(row.educations, 1);
    assert.equal(row.skills, 3);
    assert.equal(row.avatar_url, '/api/v1/files/' + row.file);
    const png = await readFile(join(host.files.profile_files, row.file + '.png'));
    assert.equal(png.length, Number(row.size_bytes));
    assert.ok(PNG.sync.read(png).width >= 100);
    const cv = catalog.find(cv => cv.ownerId === id);
    const text = await extract(await readFile(join(host.files.mock, 'cvs', id, cv.id + '.pdf')));
    for (const value of [fullName, position.toUpperCase(), 'Học viện Công nghệ Minh Hải']) {
      assert.ok(text.includes(value.replace(/\s+/g, '')), value);
    }
  }

  const mediaId = randomUUID();
  await pool.query(`INSERT INTO profile.portfolio_media(id,project_id,type,url,created_at)
    SELECT $1,id,'IMAGE','https://example.test/team',now() FROM profile.portfolio_projects LIMIT 1`, [mediaId]);
  assert.equal((await run('clean')).exitCode, 3);
  assert.equal((await pool.query('DELETE FROM profile.portfolio_media WHERE id=$1', [mediaId])).rowCount, 1);
  const asset = join(host.files.mock, 'cvs', owner.data.id, a + '.pdf');
  const previous = await readFile(asset);
  await writeFile(asset, 'team');
  assert.equal((await run('reset')).exitCode, 3);
  assert.equal(await readFile(asset, 'utf8'), 'team');
  await writeFile(asset, previous);
  host.version = manifest.version = 'v2';
  assert.ok((await check('update')).counts.updated > 0);
  await check('reset');
  await check('clean');
  await assert.rejects(readFile(asset), { code: 'ENOENT' });
  await writeFile(asset, 'outside');
  assert.equal((await run('seed')).exitCode, 3);
  await unlink(asset);
  await check('seed');
  await publish({ cvs: await cvCatalog(pool, manifest) });
  const session = await login(owner.data.lmsCode);
  const headers = { Authorization: 'Bearer ' + session.accessToken };
  const request = id => fetch(urls.mock + '/profile/cvs/' + id + '/pdf', { headers });
  assert.equal((await request(b)).status, 403);
  const original = Buffer.from(await (await request(a)).arrayBuffer());
  assert.deepEqual(original, await readFile(asset));
  const application = randomUUID();
  const receipt = await storeSnapshot(application, original);
  assert.equal(receipt.file, application + '.pdf');
  const readSnapshot = () => readFile(join(host.files.recruitment_cvs, receipt.file));
  const edit = await fetch(gateway + '/api/v1/profile/cvs/' + a, {
    method: 'PUT', headers: { ...headers, 'Content-Type': 'application/json' },
    body: JSON.stringify({ name: 'CV mới', targetPosition: 'Senior Consultant' }),
  });
  assert.equal(edit.status, 200);
  assert.ok((await extract(await renderPdf(owner.data.id, a))).includes('SENIORCONSULTANT'));
  await assert.rejects(storeSnapshot(application, pdfB));
  assert.deepEqual(await readSnapshot(), original);
  assert.ok((await run('verify', true)).conflicts.some(f => f.key === first.key && f.code === 'MODIFIED'));
}));
