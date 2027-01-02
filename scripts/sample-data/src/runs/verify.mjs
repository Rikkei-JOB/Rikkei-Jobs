import { text } from 'node:stream/consumers';
import { baselineFor, projectHost, withProjectDatabase } from './seed-project.mjs';
import { adapters } from '../domain/index.mjs';
import { execute } from '../engine/execute.mjs';

// The runner never accepts connection details from a caller. Verify the
// second registry even on reads and before exporting a drained generation.
/** @import { Run } from './registry.mjs' */
/** @import { Request } from '../types.mjs' */
/** @param {{run:Run & {baseline:string}, catalog:string, action:Request['action']|'export', target:Run}} input */
async function inspect({run, catalog, action, target}) {
  if (run.runId !== process.argv[2] || String(run.generation) !== process.argv[3]) throw new Error('STALE_RUN');
  return withProjectDatabase(run,async pool => {
    const {rowCount} = await pool.query(`SELECT 1 FROM sample_data.runs WHERE
      env=$1 AND run_id=$2::text::uuid AND generation=$3 AND owner=$4 AND state='READY'
      AND resources=$5 AND snapshot=$6 AND release=$7 AND digest=$8
      AND lifecycle->'receipt'->>'catalog'=$9 AND lifecycle->'receipt'->>'baseline'=$10
      AND (SELECT count(*) FROM sample_data.runs)=1
      AND (SELECT count(*) FROM sample_data.datasets)=1
      AND NOT EXISTS (SELECT 1 FROM sample_data.datasets
        WHERE (env,scope_id,generation) IS DISTINCT FROM ($1,$2::text,$3))
      AND NOT EXISTS (SELECT 1 FROM public.users WHERE role='ADMIN')`,
    [run.env,run.runId,run.generation,run.owner,JSON.stringify(run.resources),run.snapshot,run.release,run.digest,catalog,run.baseline]);
    if (rowCount !== 1) throw new Error('STALE_RUN');
    const host = projectHost(run,pool,catalog);
    const campus = host.internal.campus;
    if (action === 'export') {
      const unlock = await campus.freezeCampus();
      try {
        const busy = await pool.query(`SELECT 1 FROM pg_stat_activity WHERE datname=current_database()
          AND pid<>pg_backend_pid() AND backend_type='client backend'`);
        if (busy.rowCount) throw new Error('BUSY');
        return JSON.parse((await campus.snapshotCampus()).toString());
      } finally {
        await unlock();
      }
    }
    /** @type {Request} */
    const req = {env:run.env,scope:'run',group:'all',size:run.snapshot.size,
      action,runId:run.runId,dryRun:true};
    const pristine = await baselineFor(pool,campus) === run.baseline;
    Object.assign(host.internal,{pristine});
    if (action === 'update') {
      // A4 permits missing registered objects to be recreated. A generation
      // upgrade must be stricter, since this replaces the entire sandbox.
      const current = await execute(host,{...req,action:'verify'},adapters());
      if (current.exitCode) return {...current,exitCode:3};
      if (!pristine) {
        return {...current,exitCode:3,conflicts:[{code:'MODIFIED'}]};
      }
      const next = projectHost({...target,generation:run.generation},pool,catalog);
      Object.assign(next.internal,{pristine});
      const report = await execute(next,req,adapters());
      if (run.version !== target.version && report.counts.preserved) return {...report,exitCode:3,conflicts:[{code:'SURPLUS'}]};
      return report;
    }
    if (!['verify','status'].includes(action)) throw new Error('DENIED');
    return execute(host,req,adapters());
  });
}

if (import.meta.main) {
  try {
    process.stdout.write(JSON.stringify(await inspect(JSON.parse(await text(process.stdin)))));
  } catch (err) {
    const code = err instanceof Error && /^[A-Z_]+$/.test(err.message) ? err.message : 'INSPECTION_FAILED';
    console.error('RUN_ERROR_'+code);
    process.exitCode=1;
  }
}
