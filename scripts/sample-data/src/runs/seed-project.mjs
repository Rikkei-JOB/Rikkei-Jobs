import { statfs, access } from 'node:fs/promises';
import { text } from 'node:stream/consumers';
import { createRequire } from 'node:module';
import { campusBundle, createCampus, internshipCatalog, learningCatalog } from '../campus.mjs';
import { adapters } from '../domain/index.mjs';
import { identityCatalog } from '../domain/identity.mjs';
import { cvCatalog } from '../domain/profile.mjs';
import { syncSearch } from '../domain/search.mjs';
import { fingerprint } from '../engine/plan.mjs';
import { execute } from '../engine/execute.mjs';
import { installRegistry } from '../store/registry.mjs';
import { java } from './project.mjs';

/** @import {Run} from './registry.mjs' */
/** @import {SqlClient} from '../store/registry.mjs' */
/** @typedef {SqlClient & import('../preflight.mjs').ConnectionPool} Pool */
const pg = createRequire(import.meta.url)('pg');
const env = /** @type {Record<string,string>} */ (process.env);
const urls = Object.fromEntries(java.map((key, i) => [key, 'http://' + key + ':' + (8080 + i)]));
urls.mock = 'http://mock:9000';
const volumes = Object.fromEntries(['mock','profile_files','company_uploads','recruitment_cvs']
  .map(name => [name, '/data/' + name]));
/** @param {string} url */
const get = url => fetch(url, { redirect: 'error', signal: AbortSignal.timeout(10000) });
const release = '1.0.0-SNAPSHOT';

// This entry point is executed inside the private network. Connection details
// come only from this generation's container, never from the manifest or stdin.
/** @template T @param {Run} run @param {(pool:Pool) => Promise<T>} work */
export async function withProjectDatabase(run, work) {
  if (env.RUN_ID !== run.runId || env.GENERATION !== String(run.generation)
      || env.DB_USER !== 'run_' + run.runId.replaceAll('-', '') + '_' + run.generation) {
    throw new Error('STALE_RUN');
  }
  const pool = new pg.Pool({ host: 'postgres', port: 5432, database: 'jobs', user: env.DB_USER,
    password: env.DB_SECRET, connectionTimeoutMillis: 5000, statement_timeout: 30000 });
  try {
    const { rows: [session] } = await pool.query('SELECT current_user AS username');
    if (session.username !== env.DB_USER) throw new Error('WRONG_DATABASE');
    return await work(pool);
  } finally {
    await pool.end();
  }
}

/** @param {Run} run @param {Pool} pool */
export function projectHost(run, pool, expectedVersion = 'base') {
  const campus = createCampus({ url: urls.mock, key: env.CATALOG_SECRET, expectedVersion });
  const revision = env.REVISION;
  const target = {
    env: run.env, pool, release, revision, allowWrites: true,
    requiredBytes: { compact: 268435456, full: 1073741824 },
    async inspectHost() {
      const disk = await statfs('/data/mock');
      await Promise.all(Object.values(volumes).map(path => access(path, 6)));
      const health = await Promise.all(java.map(name => get(urls[name] + '/actuator/health/readiness')));
      return {
        release, revision, writesEnabled: true, healthy: health.every(r => r.ok), internalOnly: true,
        sampleDeliveryEnabled: true, campus: 'mock', mailHost: 'mailhog', mailPort: 1025,
        mailhogHealthy: (await get('http://mailhog:8025/api/v2/messages')).ok,
        mockHealthy: (await get(urls.mock + '/mock/requests')).ok,
        meetProvider: 'mock', meetUrl: urls.mock, aiProvider: 'mock',
        volumesReady: true, availableBytes: disk.bavail * disk.bsize, backupToolsReady: true,
      };
    },
  };
  // Locked BUILDING generation, inaccessible from the edge, no writers or
  // schedulers. Destructive operations must install their own backup driver.
  /** @type {import('../engine/execute.mjs').Host['withLock']} */
  const withLock = (_, work) => work();
  const noBackup = async () => { throw new Error('SEED_ONLY'); };
  return {
    target, version: run.version, seed: run.snapshot.seed, run: { runId: run.runId, generation: run.generation },
    buildManifest: () => run.snapshot, freezeCampus: campus.freezeCampus, freezeFiles: async () => async () => {},
    freezeWriters: async () => async () => {}, withLock,
    files: { root: '/data', ...volumes },
    backup: { root: '/backup', volumes, snapshotCampus: campus.snapshotCampus, postgres: noBackup },
    internal: { urls, key: env.SERVICE_SECRET, lmsKey: env.LMS_SECRET, password: env.SAMPLE_PASSWORD, campus },
  };
}

// Fingerprint business rows after warming search. A generation upgrade
// must reject even changes outside the managed A4 rows.
/** @param {Pool} pool @param {ReturnType<typeof createCampus>} campus */
export async function baselineFor(pool,campus) {
  const { rows } = await pool.query(`SELECT format('%I.%I',schemaname,tablename) AS relation
    FROM pg_tables WHERE schemaname IN ('public','ai','assessment','profile','recruitment','learning','company')
    ORDER BY 1`);
  const hashes = [];
  for (const {relation} of rows) {
    const { rows:[row] } = await pool.query(`SELECT encode(sha256(convert_to(
      coalesce(string_agg(h,'' ORDER BY h),''),'UTF8')),'hex') AS digest
      FROM (SELECT encode(sha256(convert_to(to_jsonb(t)::text,'UTF8')),'hex') h FROM ${relation} t) q`);
    hashes.push([relation,row.digest]);
  }
  return fingerprint({hashes,campus:JSON.parse((await campus.snapshotCampus()).toString())});
}

/** @param {Run} run */
async function seed(run) {
  if (run.runId !== process.argv[2] || String(run.generation) !== process.argv[3] ||
      run.state !== 'BUILDING') throw new Error('STALE_RUN');
  await withProjectDatabase(run, async pool => {
    const { snapshot, runId, generation, anchor } = run;
    const host = projectHost(run, pool);
    const registry = adapters();
    await installRegistry(pool);
    const {rows:[prior]} = await pool.query(`INSERT INTO sample_data.runs AS current
      (env,run_id,generation,owner,request_id,scenario,version,anchor,state,digest,release,snapshot,catalog_refs,resources)
      VALUES ($1,$2,$3,$4,$5,$6,$7,$8,'BUILDING',$9,$10,$11,$12,$13)
      ON CONFLICT (env,run_id) DO UPDATE SET state=current.state
      WHERE current.owner=excluded.owner AND current.generation=excluded.generation
        AND current.snapshot=excluded.snapshot AND current.release=excluded.release
        AND current.digest=excluded.digest AND current.resources=excluded.resources
      RETURNING state,lifecycle`,
    [run.env,runId,generation,run.owner,run.requestId,run.scenario,run.version,anchor,run.digest,
      JSON.stringify(run.release),JSON.stringify(snapshot),JSON.stringify(run.references),JSON.stringify(run.resources)]);
    if (prior?.state === 'READY' && prior.lifecycle?.receipt) {
      process.stdout.write(JSON.stringify(prior.lifecycle.receipt));
      return;
    }
    if (prior?.state !== 'BUILDING') throw new Error('STALE_RUN');
    for (const action of /** @type {const} */ (['seed','verify'])) {
      const report = await execute(host, { env: run.env, scope: 'run', group: 'all', size: snapshot.size,
        action, anchor, runId, dryRun: action === 'verify' }, registry);
      if (report.exitCode) throw new Error(report.conflicts[0]?.code ?? 'SEED_FAILED');
    }
    const users = await identityCatalog(pool, snapshot);
    const cvs = await cvCatalog(pool, snapshot);
    const { courses, rows } = await learningCatalog(pool, snapshot);
    const placements = await internshipCatalog(pool, snapshot);
    const bundle = campusBundle(snapshot, { users, cvs, courses, ...placements }, rows);
    const { campus } = host.internal;
    const unlock = await campus.freezeCampus();
    try {
      await campus.stageCatalog(bundle);
      await campus.activateCatalog(bundle.version);
    } finally {
      await unlock();
    }
    const job = snapshot.items.find(i => i.kind === 'job' && i.data.status === 'APPROVED');
    if (typeof job?.data.companyId === 'string' && snapshot.items.some(i => i.kind === 'profile' && i.data.isPublic)) {
      await syncSearch({ client: pool, internal: host.internal, env: run.env, scopeId: runId, generation },
        job.data.companyId);
    }
    const receipt = { runId, generation, catalog: bundle.version, baseline: await baselineFor(pool,campus) };
    const ready = await pool.query(`UPDATE sample_data.runs SET state='READY',lifecycle=$4
      WHERE env=$1 AND run_id=$2 AND generation=$3 AND state='BUILDING'
        AND NOT EXISTS (SELECT 1 FROM public.users WHERE role='ADMIN')`, [run.env,runId,generation,{receipt}]);
    if (ready.rowCount !== 1) throw new Error('UNSAFE_PROJECT');
    process.stdout.write(JSON.stringify(receipt));
  });
}

if (import.meta.main) {
  try {
    await seed(JSON.parse(await text(process.stdin)));
  } catch (error) {
    const code = error instanceof Error && /^[A-Z0-9_]{2,64}$/.test(error.message) ? error.message : 'SEED_FAILED';
    console.error('RUN_ERROR_' + code);
    process.exitCode = 1;
  }
}
