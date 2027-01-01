import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { createHash, randomUUID } from 'node:crypto';
import { cvCatalog } from '../../src/domain/profile.mjs';
import { internshipCatalog, learningCatalog } from '../../src/campus.mjs';

export async function sharedControl(stack) {
  const { host, pool, run, publish, campus, manifest, gateway } = stack;
  const seeded = await run('seed');
  assert.equal(seeded.exitCode, 0, JSON.stringify(seeded.conflicts.slice(0, 2)));
  const { courses, rows } = await learningCatalog(pool, manifest);
  await publish({ cvs: await cvCatalog(pool, manifest), courses, ...await internshipCatalog(pool, manifest) }, rows);
  const get = key => manifest.items.find(i => i.key === key).data;
  const hr = get('demo/hr/0001');
  const app = get('demo/application/0001');
  const outside = randomUUID();
  // A team application alongside the seeded ones, with the same JD and date.
  const inserted = await pool.query(`INSERT INTO recruitment.applications
    (id,job_id,user_id,company_id,job_title,company_name,cv_id,cv_snapshot_url,status,created_at,updated_at)
    SELECT $1,job_id,$2,company_id,job_title,company_name,$3,$4,'SUBMITTED',created_at,created_at
    FROM recruitment.applications WHERE id=$5`,
  [outside, randomUUID(), randomUUID(), '/api/v1/recruitment/applications/' + outside + '/cv', app.id]);
  assert.equal(inserted.rowCount, 1);
  const { rows: [counts] } = await pool.query(`SELECT count(*)::int AS total,
    count(*) FILTER (WHERE id=$1)::int AS external FROM recruitment.applications WHERE company_id=$2`,
  [outside, hr.companyId]);
  assert.equal(counts.external, 1);
  assert.ok(counts.total > 1);
  // Preserve the gateway, identity, company and recruitment APIs, PostgreSQL,
  // MailHog, Campus and Next. No more shared seed or verify after this point.
  await stack.retainReportServices();
  const hash = data => createHash('sha256').update(data).digest('hex');
  return {
    async snapshot() {
      const { rows } = await pool.query(`SELECT
        (SELECT jsonb_agg(a ORDER BY id) FROM recruitment.applications a) AS apps,
        (SELECT jsonb_agg(o ORDER BY id) FROM recruitment.offers o) AS offers,
        (SELECT jsonb_agg(h ORDER BY id) FROM recruitment.application_status_history h) AS history`);
      return { recruitment: hash(JSON.stringify(rows)), campus: hash(await campus.snapshotCampus()) };
    },
    async browse() {
      const result = spawnSync(process.execPath, ['web/node_modules/@playwright/test/cli.js', 'test',
        '--config=web/playwright.samples.config.ts', 'e2e/sample-runs.spec.ts'], {
        cwd: new URL('../../../../', import.meta.url), encoding: 'utf8', windowsHide: true,
        env: { ...process.env, ...stack.browserEnv, SAMPLE_RUNS: '1', SAMPLE_GATEWAY: gateway,
          SAMPLE_HR_PASSWORD: host.internal.password, SAMPLE_HR_EMAIL: hr.email,
          SAMPLE_TOTAL: String(counts.total), SAMPLE_ANCHOR: manifest.anchor, ACCEPTANCE_SIZE: manifest.size },
      });
      if (result.status !== 0 || !result.stdout.includes('1 passed')) {
        const lines = (result.stdout + result.stderr).split(/\r?\n/).filter(line =>
          /sample-runs\.(?:spec\.)?ts:\d+|independent\.mjs:\d+|^Error: [A-Z_]+$/.test(line));
        throw new Error('BROWSER_FAILED ' + lines.map(line =>
          line.match(/[a-z-]+\.(?:spec\.)?(?:ts|mjs):\d+|^Error: [A-Z_]+$/)?.[0]).join(' '));
      }
      const routed = JSON.parse(/ROUTED_METRICS (\[[^\n]+\])/.exec(result.stdout)?.[1] ?? '[]');
      assert.equal(routed.length, 2);
      assert.ok(routed.every(m => m.ramMiB > 0 && m.cores >= 0 && m.diskMiB > 0));
      console.log('INDEPENDENT_PASSED', counts.total, JSON.stringify(routed));
    },
  };
}
