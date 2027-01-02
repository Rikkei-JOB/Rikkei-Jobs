import { access, readFile, realpath, statfs } from 'node:fs/promises';
import { optionalLstat } from './optional-lstat.mjs';
import { execFile } from 'node:child_process';
import { promisify } from 'node:util';
import { text } from 'node:stream/consumers';
import { createRequire } from 'node:module';
import { main } from './cli.mjs';
import { java } from './runs/project.mjs';
import { campusBundle, createCampus, internshipCatalog, learningCatalog } from './campus.mjs';
import { buildManifest } from './manifest.mjs';
import { listEntries, readDataset } from './store/registry.mjs';
import { verifyCampusFile } from './engine/backup.mjs';
import { execute } from './engine/execute.mjs';
import { adapters } from './domain/index.mjs';
import { identityCatalog } from './domain/identity.mjs';
import { cvCatalog } from './domain/profile.mjs';

const pg = createRequire(import.meta.url)('pg');
/** @import { Request } from './types.mjs' */
/** @typedef {import('./store/registry.mjs').SqlClient & import('./preflight.mjs').ConnectionPool} Pool */
const command = promisify(execFile);
const volumes = Object.fromEntries(['profile_files','company_uploads','recruitment_cvs','mock']
  .map(name=>[name,'/data/'+name]));
const urls = Object.fromEntries(java.map((name,i)=>[name,'http://'+name+':'+(8080+i)]));
urls.mock = 'http://mock:9000';
const release = '1.0.0-SNAPSHOT';
/** @param {string} url */
const get = async url => (await fetch(url,{redirect:'error',signal:AbortSignal.timeout(10000)})).ok;

export async function readCampusVersion(file = '/data/mock/sample-catalog/active.json') {
  const info = await optionalLstat(file);
  if (!info) return 'base';
  if (!info.isFile() || info.nlink !== 1 || await realpath(file) !== file) throw new Error('INVALID_POINTER');
  const {version,pending} = JSON.parse(await readFile(file,'utf8'));
  if (pending || !/^(base|[a-f0-9]{64})$/.test(version)) throw new Error('INVALID_POINTER');
  return version;
}

// Reconstruct the union of installed groups so publishing a partial seed
// never removes a different group's users. Only registered keys can enter.
/** @param {Pool} pool @param {import('./store/registry.mjs').Scope} scope
 * @param {ReturnType<typeof createCampus>} campus @param {Request} req */
export async function publish(pool, scope, campus, req) {
  const dataset = await readDataset(pool,scope);
  if (!dataset && req.action === 'clean' && await readCampusVersion() === 'base') return;
  if (dataset?.state !== 'READY') throw new Error('NOT_READY');
  const entries = await listEntries(pool,scope);
  if (!entries.length) {
    if (req.action !== 'clean') throw new Error('NO_DATASET');
    await campus.restoreCatalog('base');
    return;
  }
  const manifest = buildManifest({...req,action:'verify',group:'all',size:dataset.size},dataset);
  const keys = new Set(entries.map(item=>item.key));
  manifest.items = manifest.items.filter(item=>keys.has(item.key));
  const users = await identityCatalog(pool,manifest);
  const cvs = await cvCatalog(pool,manifest);
  const {courses,rows} = await learningCatalog(pool,manifest);
  const bundle = campusBundle(manifest,{users,cvs,courses,...await internshipCatalog(pool,manifest)},rows);
  await campus.stageCatalog(bundle);
  await campus.activateCatalog(bundle.version);
}

/** @param {any} input @param {Request} req @param {Pool} pool */
async function run(input,req,pool) {
  const {env,version,seed,revision,user,database,dbPassword,allowWrites,requiredBytes} = input;
  if (req.scope !== 'shared' || req.env !== env) throw new Error('INVALID_SCOPE');
  const campus = createCampus({url:urls.mock,key:input.catalogKey,expectedVersion:await readCampusVersion()});
  const snapshotCampus = async () => {
    const data = await campus.snapshotCampus();
    await verifyCampusFile(volumes.mock,data);
    return data;
  };
  /** @type {import('./engine/backup.mjs').Sources['postgres']} */
  const postgres = async (mode,file) => {
    await command('sh',['ops/backup.sh',mode,file],{env:{PATH:process.env.PATH,
      PGDATABASE:database,PGUSER:user,PGPASSWORD:dbPassword,PGHOST:'postgres',PGCONNECT_TIMEOUT:'5'}});
  };
  const target = {
    env,pool,revision,release,allowWrites,requiredBytes,
    async inspectHost() {
      const disks = await Promise.all([...Object.values(volumes),'/backup'].map(async dir=>{
        await access(dir,dir === volumes.mock ? 5 : 7);
        return statfs(dir);
      }));
      const healthy = await Promise.all(java.map(name=>get(urls[name]+'/actuator/health/readiness')));
      await snapshotCampus();
      const tools = await Promise.all(['pg_dump','pg_restore'].map(name=>command(name,['-V'])));
      return {
        release,revision,writesEnabled:allowWrites,healthy:healthy.every(Boolean),internalOnly:true,
        campus:'mock',sampleDeliveryEnabled:true,mailHost:'mailhog',mailPort:1025,
        mailhogHealthy:await get('http://mailhog:8025/api/v2/messages'),mockHealthy:await get(urls.mock+'/mock/requests'),
        meetProvider:'mock',meetUrl:urls.mock,aiProvider:'mock',volumesReady:true,
        availableBytes:Math.min(...disks.map(d=>d.bsize*d.bavail)),
        backupToolsReady:tools.every(t=>t.stdout.includes('PostgreSQL) 16.')),
      };
    },
  };
  // Host already holds the deploy lock and validates the drained stack.
  // Extend the Campus lease through catalog publication and verification.
  /** @type {{unlock?:()=>Promise<void>}} */
  const lease = {};
  const drained = async () => {
    if (!lease.unlock) throw new Error('NO_BARRIER');
    return async ()=>{};
  };
  /** @type {import('./engine/execute.mjs').Host} */
  const host = {
    target,version,seed,withLock:(_,work)=>work(),
    async freezeCampus() {
      lease.unlock = await campus.freezeCampus();
      await snapshotCampus();
      return async ()=>{};
    },
    freezeFiles:drained,freezeWriters:drained,files:{root:'/data',...volumes},
    backup:{root:'/backup',volumes,postgres,snapshotCampus,metadata:{revision}},
    internal:{urls,key:input.key,lmsKey:input.lmsKey,password:input.password,campus},
  };
  const registry = adapters();
  try {
    const report = await execute(host,req,registry);
    if (!req.dryRun && !report.exitCode) {
      if (!lease.unlock) throw new Error('NO_BARRIER');
      await publish(pool,{env,scopeId:'shared',generation:1},campus,req);
      await snapshotCampus();
    }
    return report;
  } finally { await lease.unlock?.(); }
}

if (import.meta.main) {
  try {
    const input = JSON.parse(await text(process.stdin));
    const pool = new pg.Pool({host:'postgres',port:5432,user:input.user,database:input.database,
      password:input.dbPassword,connectionTimeoutMillis:5000,statement_timeout:30000});
    try {
      process.exitCode = await main(input.argv,input.actor,req=>run(input,req,pool),undefined,true);
    } finally { await pool.end(); }
  } catch { process.exitCode = 5; }
}
