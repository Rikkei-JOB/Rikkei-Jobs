import { isDeepStrictEqual } from 'node:util';
import { buildManifest } from '../manifest.mjs';
import { countsFor } from '../engine/verify.mjs';
import { authorize } from './auth.mjs';
import { runRegistry, snapshotFor } from './registry.mjs';
import { projectSpec } from './project.mjs';
import { projectDriver } from './retirement.mjs';
export { drain, retire } from './retirement.mjs';

/** @import { Request, Report } from '../types.mjs' */
/** @import { Run, Release } from './registry.mjs' */
/** @import { RunActor } from './auth.mjs' */
/** @typedef {import('../../edge/routes.mjs').RouteHost & {
 * env:Request['env'], pool:import('../store/registry.mjs').SqlClient, version:string, seed:string, release:Release,
 * withLock:<T>(scope:object,work:()=>Promise<T>)=>Promise<T>,
 * withRouteLock:<T>(work:()=>Promise<T>)=>Promise<T>, driver?:ReturnType<typeof projectDriver>
 * }} RunHost */
/** @typedef {Report & {scenario?:string,anchor?:string,roles?:unknown[],origin?:string}} RunReport */
const today = () => new Intl.DateTimeFormat('en-CA', { timeZone:'Asia/Ho_Chi_Minh' }).format(new Date());

/** @param {(Pick<Run,'scenario'|'anchor'|'version'|'snapshot'> & Partial<Run>) | null} run
 * @param {string} phase @param {Partial<RunReport>} [details] @returns {RunReport} */
function result(run, phase, details = {}) {
  const roles = [...new Set(run?.snapshot.items.map(i => i.data.role)
    .filter(role => ['HR','CANDIDATE','STAFF','MENTOR'].includes(String(role))))];
  return {
    counts: countsFor([]), conflicts: [], elapsedMs:0, bytes:0, exitCode:0, phase, ...details,
    runId:run?.runId, generation:run?.generation, version:run?.version ?? null,
    scenario:run?.scenario, anchor:run?.anchor, roles,
  };
}

/** @param {Run|null} run @param {string} code @param {Report['exitCode']} exitCode */
function failed(run, code, exitCode) {
  return result(run, run?.state ?? 'request', {exitCode, conflicts:[{code}]});
}

// Never select the newest project on behalf of an old worker. Keep the
// generation lock until delivery to that exact project has completed.
/** @param {RunHost} host @param {RunActor} actor @param {Pick<Run,'runId'|'generation'>} event
 * @param {(run:Run)=>Promise<void>} dispatch */
export async function deliver(host, actor, event, dispatch) {
  const scope = {env:host.env, scopeId:event.runId, generation:event.generation};
  return host.withLock(scope, async () => {
    const run = await runRegistry(host.pool, host.release).get(actor, host.env, event.runId, 'update');
    if (run.state !== 'READY' || run.lifecycle || run.generation !== event.generation) return false;
    await dispatch(run);
    return true;
  });
}

/** @param {Run} run @param {string} action @param {RunHost} host @param {Request} req */
function replacement(run, action, host, req) {
  const {lifecycle, origin, ...source} = run;
  const target = {...source, state:'BUILDING', generation:run.generation+1, resources:[]};
  if (action === 'update') {
    const {size, seed, anchor} = run.snapshot;
    const snapshot = snapshotFor(run.scenario, buildManifest({...req, group:'all', size},
      {version:host.version, seed, anchor}));
    const keys = new Set(snapshot.items.map(i => i.key));
    if (run.snapshot.items.some(i => !keys.has(i.key))) throw new Error('SURPLUS');
    const refs = snapshot.items.flatMap(i => Array.isArray(i.data.readOnlyRefs) ? i.data.readOnlyRefs : []);
    Object.assign(target,{snapshot, version:snapshot.version, references:[...new Set(refs)].sort()});
  }
  return target;
}

/** @param {RunHost} host @param {RunActor} actor @param {Request} req
 * @param {ReturnType<typeof runRegistry>} registry @param {string} runId */
async function locked(host, actor, req, registry, runId) {
  const {env, action, dryRun} = req;
  const get = () => registry.get(actor,env,runId,action);
  let run = await get();
  const driver = host.driver ?? projectDriver(host);
  const route = host.withRouteLock.bind(host);
  const withdraw = () => route(() => driver.unpublishRoute(run));
  // CAS the pointer and journal in a single statement. C1's current generation
  // remains inaccessible and unchanged until a verified candidate wins.
  /** @param {string} state @param {Run['lifecycle']} lifecycle @param {Run} [pointer] */
  async function save(state, lifecycle, pointer = run) {
    const saved = await host.pool.query(`UPDATE sample_data.runs SET state=$6, lifecycle=$7,
      generation=$8, resources=$9, version=$10, snapshot=$11, catalog_refs=$12, origin=$14
      WHERE env=$1 AND run_id=$2 AND generation=$3 AND owner=$4 AND state=$5
        AND lifecycle IS NOT DISTINCT FROM $13::jsonb`,
    [env,runId,run.generation,run.owner,run.state,state,lifecycle,pointer.generation,
      JSON.stringify(pointer.resources),pointer.version,pointer.snapshot,JSON.stringify(pointer.references),run.lifecycle,pointer.origin]);
    if (saved.rowCount !== 1) throw new Error('STALE_RUN');
    run = {...pointer,state,lifecycle};
  }

  if (action === 'status' || action === 'verify') {
    if (run.state !== 'READY' || run.lifecycle) return action === 'status'
      ? result(run,run.lifecycle && run.state === 'READY' ? 'RECOVERY_REQUIRED' : run.state) : failed(run,'NOT_READY',5);
    return result(run,action,{...await driver.check(run,action),origin:run.origin});
  }
  if (action === 'seed' && run.state === 'READY' && !run.lifecycle) return result(run,'READY',{origin:run.origin});
  if (run.state === 'CLEANED') return action === 'clean' || action === 'seed'
    ? result(run,run.state) : failed(run,'NOT_READY',3);
  // Compose mounts the installed generator. Check its revision and the entire
  // service inventory before recording withdrawal or resuming an interrupted build.
  if (['reset','update','seed'].includes(action) && (!run.release.revision
      || run.release.revision !== host.revision || !isDeepStrictEqual(run.release.images,host.release.images))) {
    return failed(run,'RELEASE_MISMATCH',4);
  }
  let job = run.lifecycle;
  if (job && job.action !== action) {
    // Withdrawal finished, but a last-minute edit invalidated the update.
    // Only an explicit reset or clean may replace this intent. Keep the
    // original generation offline and back it up before any retirement.
    if (job.action !== 'update' || job.phase !== 'modified' || run.state !== 'RECOVERY_REQUIRED'
        || !['reset','clean'].includes(action)) return failed(run,'RECOVERY_REQUIRED',5);
    if (dryRun) return result(run,'recovery');
    const target = action === 'reset' ? replacement(run,action,host,req) : undefined;
    await save('DRAINING',job = {action,phase:'drain',target});
  }
  if (job?.phase === 'modified') return failed(run,'MODIFIED',3);
  if (dryRun && job) return result(run,'recovery');
  if (!job) {
    if (action === 'seed') {
      if (run.state !== 'RESERVED') return failed(run,'NOT_READY',5);
      job = {action, phase:'build', target:{...run,state:'BUILDING'}};
    } else {
      if (run.state !== 'READY') return failed(run,'NOT_READY',5);
      const target = action === 'clean' ? undefined : replacement(run,action,host,req);
      if (action === 'update' && target) {
        const review = await driver.check(run,action,target);
        if (review.exitCode || dryRun || isDeepStrictEqual(target.snapshot,run.snapshot)) {
          return result(run,'update',review);
        }
      }
      if (!isDeepStrictEqual(run.resources,projectSpec(run,host).resources)) return failed(run,'UNOWNED_PROJECT',3);
      if (dryRun) {
        const review = await driver.check(run,'status');
        return result(run,'preview',{...review,phase:'preview'});
      }
      job = {action, phase:'withdraw',target};
    }
    // Writing intent does not change READY. A failed proxy reload must leave
    // the old port reserved and the revoked edge available for another try.
    await save(run.state,job);
  }
  let report;
  try {
    if (job.phase === 'withdraw') {
      await withdraw();
      await save('DRAINING',job = {...job,phase:'drain'});
    }
    if (job.phase === 'drain') {
      if (action === 'update') {
        const review = await driver.check(run,action,job.target);
        if (review.exitCode === 3) {
          await save('RECOVERY_REQUIRED',{action,phase:'modified'});
          return result(run,'recovery',review);
        }
        if (review.exitCode) throw new Error('UPDATE_CHECK_FAILED');
      }
      await driver.drain(run);
      await save('DRAINING',job = {...job,phase:'backup'});
    }
    if (job.phase === 'backup') {
      const backup = await driver.backup(run);
      await save('DRAINING',job = {...job,phase:'retire',backup});
    }
    if (job.phase === 'retire') {
      await driver.retire(run,run.resources,job.backup);
      if (action === 'clean') {
        await save('CLEANED',null,{...run,origin:undefined,resources:[]});
        return result(run,'CLEANED',{bytes:job.backup.bytes});
      }
      await save('BUILDING',job = {...job,phase:'build'});
    }
    if (job.phase === 'build') {
      await save('BUILDING',job);
      if (!job.target.resources.length) {
        await driver.provision(job.target,async (candidate,resources) => {
          if (!isDeepStrictEqual(resources,projectSpec(job.target,host).resources)) throw new Error('INVALID_INVENTORY');
          await save('BUILDING',job = {...job,target:{...job.target,resources}});
        });
      } else {
        await driver.resume(job.target);
      }
      await save('BUILDING',job = {...job,phase:'verify'});
    }
    if (job.phase === 'verify') {
      await save('BUILDING',job);
      report = await driver.check(job.target,'verify');
      if (report.exitCode) throw new Error('VERIFY_FAILED');
      const verified = job.target;
      await save('READY',job = {action,phase:'publish',bytes:job.backup?.bytes ?? 0},verified);
    } else if (job.phase === 'publish') {
      await withdraw();
      report = await driver.check(run,'verify');
      if (report.exitCode) throw new Error('VERIFY_FAILED');
      await save('READY',job);
    } else throw new Error('INVALID_JOURNAL');
    const origin = await route(() => driver.publishRoute(run));
    await save('READY',null,{...run,origin});
    return result(run,'READY',{...report,phase:'READY',origin,bytes:job.bytes});
  } catch (error) {
    if (run.lifecycle?.phase !== 'withdraw') {
      if (run.state === 'READY') await withdraw();
      await save('RECOVERY_REQUIRED',run.lifecycle);
    }
    const code = error instanceof Error && /^CAPACITY_[A-Z_]+$/.test(error.message) ? error.message : 'RECOVERY_REQUIRED';
    return failed(run,code,code === 'RECOVERY_REQUIRED' ? 5 : 4);
  }
}

/** @param {RunHost} host @param {RunActor} actor @param {Request} req */
export async function executeRun(host, actor, req) {
  const start = performance.now();
  try {
    const {env,action,requestId,scenario} = req;
    if (req.scope !== 'run' || env !== host.env || typeof req.dryRun !== 'boolean'
      || !['status','verify','seed','reset','clean','update'].includes(action)) throw new Error('DENIED');
    authorize(actor,{env,owner:actor.subject,state:'RESERVED'},action);
    const registry = runRegistry(host.pool,{images:host.release.images, revision:host.revision});
    /** @param {Run} run */
    const apply = run => host.withLock({env,scopeId:run.runId,generation:run.generation},
      () => locked(host,actor,req,registry,run.runId));
    let report;
    if (action === 'seed') {
      if (!scenario || !requestId) throw new Error('DENIED');
      const manifest = buildManifest({...req,group:'all'},{version:host.version,seed:host.seed,anchor:today()});
      if (req.dryRun) return result({snapshot:snapshotFor(scenario,manifest),scenario,
        version:host.version,anchor:manifest.anchor},'preview');
      report = await host.withLock({env,owner:actor.subject,requestId},
        async () => apply(await registry.reserve(actor,req,manifest)));
    } else {
      if (!req.runId) throw new Error('DENIED');
      report = await apply(await registry.get(actor,env,req.runId,action));
    }
    return {...report,elapsedMs:Math.round(performance.now()-start)};
  } catch (error) {
    if (!(error instanceof Error)) return failed(null,'RUN_FAILED',5);
    if (['DENIED','UNKNOWN_SCENARIO'].includes(error.message)) return failed(null,error.message,2);
    if (['REQUEST_CONFLICT','SURPLUS'].includes(error.message)) return failed(null,error.message,3);
    return failed(null,'RUN_FAILED',5);
  }
}
