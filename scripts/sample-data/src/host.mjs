import { constants } from 'node:fs';
import { lstat, open, readFile, realpath, statfs } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { execFile, spawnSync } from 'node:child_process';
import { promisify, isDeepStrictEqual } from 'node:util';
import { availableParallelism, freemem, loadavg, userInfo } from 'node:os';
import { isAbsolute, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createRequire } from 'node:module';
import { optionalLstat } from './optional-lstat.mjs';
import { parseRequest } from './request.mjs';
import { main } from './cli.mjs';
import { java, currentRelease, dockerCommand } from './runs/project.mjs';
import { runRegistry } from './runs/registry.mjs';
import { installRegistry } from './store/registry.mjs';
import { shared } from './shared-host.mjs';

const pg = createRequire(import.meta.url)('pg');
/** @import { Request, Actor } from './types.mjs' */
/** @typedef {Actor & {hash:string,manageAllRuns?:boolean}} Operator
 * @typedef {{stateDir:string,project:string,revision:string,releaseId:string,tool:string,
 *   infrastructure:Record<string,string>,env:Request['env'],actors:Operator[],version:string,
 *   seed:string,domain:string,capacity:Record<string,import('./runs/capacity.mjs').Budget>,
 *   registry:Record<string,string>,allowWrites:boolean,requiredBytes:Record<string,number>,
 *   proxyService?:'nginx'|'caddy',maintenance:boolean,backupDir:string,campusDir:string,password:string}} Config
 * @typedef {{images:Record<string,string>,ids:Record<string,string>}} Release */
const root = fileURLToPath(new URL('../', import.meta.url));
const pinned = /^[a-z0-9][a-z0-9./_:-]*@sha256:[a-f0-9]{64}$/;
const digest = /^sha256:[a-f0-9]{64}$/;
/** @param {unknown} ok */
const requireSafe = ok => { if (!ok) throw new Error('HOST_UNSAFE'); };

/** @param {string} path */
export async function checkedPath(path, directory = false) {
  requireSafe(isAbsolute(path) && await realpath(path) === path);
  const info = await lstat(path);
  requireSafe(directory ? info.isDirectory() : info.isFile() && info.nlink === 1);
  return info;
}

/** @param {string} path */
async function json(path) {
  await checkedPath(path);
  return JSON.parse(await readFile(path, 'utf8'));
}

export async function loadHost() {
  const path = join(root,'ops','host.json');
  const info = await checkedPath(path);
  requireSafe((info.mode & 0o077) === 0 && [0,process.getuid?.() ?? -1].includes(info.uid));
  return json(path);
}

// Keep the open file description on the coordinator. flock(1) inherits only
// this descriptor. Its exit cannot release the lock before work has settled.
/** @template T @param {string} dir @param {string} name @param {boolean} shared @param {()=>Promise<T>} work */
async function locked(dir, name, shared, work, wait = false) {
  await checkedPath(dir,true);
  const file = await open(join(dir,name),constants.O_CREAT | constants.O_NOFOLLOW | constants.O_RDWR,0o600);
  try {
    const stat = await file.stat();
    requireSafe(stat.isFile() && stat.nlink === 1);
    const args = [shared ? '-s' : '-x', ...(wait ? [] : ['-n']), '3'];
    const {status} = spawnSync('flock',args,{stdio:['ignore','ignore','ignore',file.fd]});
    if (status !== 0) throw new Error('LOCKED');
    return await work();
  } finally { await file.close(); }
}

/** @template T @param {Config} host @param {Request} req @param {()=>Promise<T>} work */
export function deployLock(host, req, work) {
  return locked(host.stateDir,'deploy.lock',req.scope === 'run' || req.dryRun === true,work);
}

/** @template T @param {Config} host @param {any} scope @param {()=>Promise<T>} work */
export function scopeLock(host, scope, work) {
  const key = scope.scopeId ? ['run',scope.scopeId.toLowerCase()] : ['request',scope.owner,scope.requestId];
  const id = createHash('sha256').update(JSON.stringify([host.env,...key])).digest('hex');
  return locked(host.stateDir,'sample-'+id+'.lock',false,work);
}

/** @param {Config} config @returns {Promise<Release>} */
export async function readRelease(config) {
  const {stateDir,revision,releaseId,infrastructure,tool,project} = config;
  requireSafe(typeof project === 'string' && /^[a-z0-9][a-z0-9_-]*$/.test(project)
    && pinned.test(tool) && releaseId && config.seed && config.version);
  await checkedPath(stateDir,true);
  const current = await json(join(stateDir,'current.json'));
  requireSafe(current.git_sha === revision && current.release_id === releaseId);
  const journal = join(stateDir,'deployment.json');
  const present = await optionalLstat(journal);
  if (present) {
    const {phase,target,previous} = await json(journal);
    requireSafe(isDeepStrictEqual(current,phase === 'complete' ? target : phase === 'rolled_back' ? previous : null));
  } else requireSafe(config.env === 'local');
  const release = await currentRelease(stateDir,infrastructure);
  for (const key of [...java,'mock','web']) requireSafe(digest.test(current.image_ids?.[key]));
  return {images:release.images, ids:current.image_ids};
}

/** @param {Config} config @param {Release} release @param {Request} req */
async function checkImages(config, release, req) {
  const entries = Object.entries(release.images).filter(([k])=>req.scope === 'run' || k !== 'runner');
  const ids = JSON.parse(await dockerCommand({},['image','inspect',...entries.map(([,v])=>v),config.tool]));
  for (const [index,[key]] of entries.entries()) {
    if (['postgres','mailhog','runner'].includes(key)) release.ids[key] = ids[index].Id;
    else requireSafe(ids[index].Id === release.ids[key]);
  }
  requireSafe(ids.at(-1).Config.Labels?.['org.opencontainers.image.revision'] === config.revision);
}

/** @param {Config} host */
async function measure(host) {
  const dockerRoot = await dockerCommand({},['info','--format','{{.DockerRootDir}}']);
  const disks = await Promise.all([host.stateDir,dockerRoot].map(path=>statfs(path)));
  return {ram:freemem(),cpu:Math.floor(1000*(availableParallelism()-loadavg()[0])),
    disk:Math.min(...disks.map(d=>d.bsize*d.bavail))};
}

/** @param {Config} config @param {Operator} actor @param {string[]} argv @param {Request} req @param {Release} release */
async function runs(config, actor, argv, req, release) {
  const {env,stateDir,domain,capacity,version,seed,revision,registry} = config;
  const pool = new pg.Pool({...registry,connectionTimeoutMillis:5000,statement_timeout:30000});
  const store = runRegistry(pool,release);
  /** @type {import('./runs/lifecycle.mjs').RunHost} */
  const host = {
    env,stateDir,domain,capacity,version,seed,revision,release,pool,
    recordResources:store.recordResources, measure:()=>measure(config),
    withLock:(scope,work)=>scopeLock(config,scope,work),
    withRouteLock:work=>locked(stateDir,'sample-route.lock',false,work,true),
    async access(run) {
      const owner = config.actors.find(a=>a.subject === run.owner);
      if (!owner?.hash) throw new Error('DENIED');
      return {actor:owner,hash:owner.hash,run:await store.get(owner,env,run.runId,'open')};
    },
    async proxy(action,project,port) {
      requireSafe((await readFile('/etc/jobs-samples/domain','utf8')).trim() === domain);
      await promisify(execFile)('bash',[join(root,'ops/routes.sh'),action,project.name,String(port ?? 0)]);
    },
  };
  try {
    if (!(req.dryRun && req.action === 'seed')) {
      for (const name of ['runs','sample-capacity','run-backups']) {
        const dir = join(stateDir,name);
        if (await optionalLstat(dir)) await checkedPath(dir,true);
      }
      requireSafe(registry?.host && registry.database && registry.user);
      if (!req.dryRun && req.action === 'seed') {
        requireSafe(/^\$2[aby]\$1[0-4]\$[./A-Za-z0-9]{53}$/.test(actor.hash)
          && actor.permissions.includes('read')
          && config.actors.filter(a=>a.hash === actor.hash).length === 1);
      }
      if (!req.dryRun) {
        requireSafe(domain && (env !== 'local' || domain === 'localhost'));
        if (req.action !== 'clean') requireSafe(capacity?.[env]);
        await locked(stateDir,'sample-install.lock',false,async () => {
          const {rows:[row]} = await pool.query("SELECT to_regclass('sample_data.run_history') AS installed");
          if (!row.installed) await installRegistry(pool);
        },true);
      }
    }
    return await main(argv,actor,async ()=>{throw new Error('INVALID_SCOPE');},host);
  } finally { await pool.end(); }
}

/** @param {number} exitCode @param {string} code */
function failure(exitCode,code) {
  console.log(JSON.stringify({phase:'host',exitCode,conflicts:[{code}]}));
  return exitCode;
}

// C6 calls this only after authenticating its OIDC subject. The local entry
// below obtains its subject from getpwuid, never from flags or environment.
/** @param {Config} config @param {string[]} argv @param {string} subject */
export async function launch(config, argv, subject) {
  let actor, req;
  try {
    const matches = config.actors.filter(a=>a.subject === subject);
    requireSafe(matches.length === 1);
    actor = matches[0];
    req = parseRequest(argv,actor);
    requireSafe(req.env === config.env);
  } catch { return failure(2,'DENIED'); }
  try {
    return await deployLock(config,req,async () => {
      const release = await readRelease(config);
      if (!req.dryRun) requireSafe(config.allowWrites === true);
      if (!(req.scope === 'run' && req.action === 'seed' && req.dryRun)) await checkImages(config,release,req);
      if (req.scope === 'run') return runs(config,actor,argv,req,release);
      return shared(config,actor,argv,req,release);
    });
  } catch (error) {
    return failure(4,error instanceof Error && error.message === 'LOCKED' ? 'LOCKED' : 'HOST_UNSAFE');
  }
}

if (import.meta.main) {
  process.stdout.on('error',()=>{});
  process.on('SIGHUP',()=>{});
  try {
    const config = await loadHost();
    requireSafe(config.env === 'local');
    process.exitCode = await launch(config,process.argv.slice(2),userInfo().username);
  } catch { process.exitCode = failure(4,'HOST_UNSAFE'); }
}
