import test from 'node:test';
import assert from 'node:assert/strict';
import { main } from '../src/cli.mjs';
import { withDb } from './support/db.mjs';
import { installRegistry } from '../src/store/registry.mjs';
import { executeRun, deliver } from '../src/runs/lifecycle.mjs';
import { runRegistry } from '../src/runs/registry.mjs';
import { services, projectSpec } from '../src/runs/project.mjs';
import { mkdtemp, rm, writeFile, unlink } from 'node:fs/promises';
import { join } from 'node:path';
import { projectDriver } from '../src/runs/retirement.mjs';
import { admit } from '../src/runs/capacity.mjs';
import { tmpdir } from 'node:os';

const actor = { subject: 'alice', permissions: ['read','manage:run'], environments: ['local'] };
const req = { env:'local', scope:'run', group:'all', size:'compact', action:'seed',
  scenario:'UT-OFFER-01', requestId:'fixture', dryRun:false };

test('lateEvent, failed withdrawals, backup and rebuild recovery', t => withDb(async pool => {
  await installRegistry(pool);
  const trace = [];
  let failure;
  const step = name => {
    trace.push(name);
    if (failure === name) throw new Error('secret in transport');
  };
  const host = {
    pool, env:'local', domain:'localhost', revision:'a'.repeat(40), stateDir:tmpdir(), version:'v1', seed:'fixture',
    release:{ images:Object.fromEntries(services.map(s => [s,'example/image@sha256:'+'a'.repeat(64)])) },
    withLock:async (s,work) => { step(s.requestId ? 'request' : 'lock'); return work(); },
    withRouteLock:async work => work(),
    driver:{
      provision:async (run,record) => { await record(run, projectSpec(run,host).resources); step('build'); },
      check:async (_,action) => { step(action); return {exitCode:0}; },
      publishRoute:async () => { step('publish'); return 'https://example.test'; },
      unpublishRoute:async () => step('withdraw'),
      drain:async () => step('drain'),
      backup:async () => { step('backup'); return {bytes:99}; },
      retire:async () => step('retire'),
    },
  };
  const registry = runRegistry(pool,host.release);
  const seed = () => executeRun(host,actor,req);
  const before = await seed();
  assert.equal(before.exitCode,0);
  assert.deepEqual(trace,['request','lock','build','verify','publish']);
  const runId = before.runId;
  const read = () => registry.get(actor,'local',runId,'status');
  const call = (action,dryRun=false,who=actor) => executeRun(host,who,
    {action,dryRun,runId,scope:'run',env:'local',group:'all',size:'compact'});
  const oldEvent = {runId,generation:before.generation};
  const send = event => deliver(host,actor,event,async () => step('event'));
  assert.equal(await send(oldEvent),true);
  trace.length=0;
  const retry = await seed();
  assert.equal(retry.runId,runId);
  assert.equal(retry.origin,before.origin);
  const log=t.mock.method(console,'log',()=>{});
  const argv=['seed','--scope=run','--env=local','--scenario=UT-OFFER-01','--requestId=fixture'];
  const shared=async () => assert.fail('shared client should never be opened');
  assert.equal(await main(argv,actor,shared,host),0);
  assert.equal(await main([...argv,'--apply'],actor,shared,host),0);
  const summary=JSON.parse(log.mock.calls[1].arguments[0]);
  assert.equal(summary.runId,runId);
  assert.equal(summary.scenario,'UT-OFFER-01');
  assert.equal(summary.version,'v1');
  assert.match(summary.anchor,/^\d{4}-\d{2}-\d{2}$/);
  assert.ok(summary.roles.includes('CANDIDATE'));
  assert.ok(summary.instructions);
  assert.doesNotMatch(JSON.stringify(summary),/fixture|alice|private|secret|password|snapshot/);
  log.mock.restore();
  assert.equal((await call('open',false,{...actor,permissions:['read']})).exitCode,2);
  const original=await read();
  const images=host.release.images;
  for (const change of ['revision','images']) {
    if (change==='revision') host.revision='b'.repeat(40);
    else host.release.images={...images,runner:'example/image@sha256:'+'b'.repeat(64)};
    for (const action of ['reset','update']) {
      for (const preview of [true,false]) {
        const denied=await call(action,preview);
        assert.equal(denied.exitCode,4);
        assert.equal(denied.conflicts[0].code,'RELEASE_MISMATCH');
      }
    }
    assert.deepEqual(await read(),original);
    assert.equal(trace.includes('withdraw'),false);
    host.revision='a'.repeat(40);
    host.release.images=images;
  }
  await pool.query("UPDATE sample_data.runs SET resources='[]' WHERE run_id=$1",[runId]);
  assert.equal((await call('reset')).exitCode,3);
  assert.equal(trace.includes('withdraw'),false);
  await pool.query("UPDATE sample_data.runs SET resources=$2 WHERE run_id=$1",
    [runId,JSON.stringify(original.resources)]);
  assert.equal((await call('clean',false,{...actor,subject:'bob'})).exitCode,2);
  assert.equal((await call('reset',true)).exitCode,0);
  assert.equal(trace.includes('withdraw'),false);
  failure='withdraw';
  assert.equal((await call('reset')).exitCode,5);
  assert.equal((await read()).state,'READY');
  assert.equal(trace.includes('drain'),false);
  await assert.rejects(registry.get(actor,'local',runId,'open'),/NOT_READY/);
  failure='drain';
  assert.equal((await call('reset')).exitCode,5);
  assert.equal(trace.includes('backup'),false);
  failure='backup';
  assert.equal((await call('reset')).exitCode,5);
  assert.equal((await read()).state,'RECOVERY_REQUIRED');
  assert.equal(trace.includes('retire'),false);
  assert.equal(await send(oldEvent),false);
  failure='verify';
  assert.equal((await call('reset')).exitCode,5);
  assert.equal((await read()).generation,1);
  assert.equal((await read()).state,'RECOVERY_REQUIRED');
  assert.equal(trace.includes('publish'),false);
  failure=undefined;
  const after = await call('reset');
  assert.equal(after.runId,before.runId);
  assert.equal(after.generation,before.generation+1);
  assert.equal(await send(oldEvent),false);
  assert.equal(trace.filter(x => x==='retire').length,1);
  assert.equal((await read()).state,'READY');
  host.version='v2';
  failure='update';
  assert.notEqual((await call('update')).exitCode,0);
  assert.equal((await read()).version,'v1');
  failure=undefined;
  failure='verify';
  assert.equal((await call('update')).exitCode,5);
  assert.equal((await read()).version,'v1');
  failure='publish';
  assert.equal((await call('update')).exitCode,5);
  assert.equal((await read()).state,'RECOVERY_REQUIRED');
  failure=undefined;
  assert.equal((await call('update')).version,'v2');
  assert.equal((await read()).snapshot.version,'v2');
  const beforeRace = await read();
  trace.length=0;
  host.version='v3';
  let reviews = 0;
  const check = host.driver.check;
  host.driver.check = async (run,action) => action === 'update' && ++reviews > 1
    ? {exitCode:3,conflicts:[{code:'MODIFIED'}]} : check(run,action);
  assert.equal((await call('update')).exitCode,3);
  assert.equal((await read()).state,'RECOVERY_REQUIRED');
  assert.equal((await read()).generation,beforeRace.generation);
  assert.equal((await read()).version,'v2');
  assert.deepEqual(trace,['lock','update','withdraw']);
  assert.equal((await call('clean',true)).exitCode,0);
  assert.equal((await read()).lifecycle.action,'update');
  failure='retire';
  const failed = await call('clean');
  assert.deepEqual(trace.slice(-3),['drain','backup','retire']);
  assert.equal(failed.exitCode,5);
  assert.doesNotMatch(JSON.stringify(failed),/secret/);
  failure=undefined;
  assert.equal((await call('clean')).exitCode,0);
  assert.equal((await read()).state,'CLEANED');
  assert.equal((await read()).resources.length,0);
  const history = await pool.query(`SELECT generation,state,phase,backup
    FROM sample_data.run_history WHERE run_id=$1 ORDER BY ordinal`,[runId]);
  assert.equal(history.rows.at(-1).state,'CLEANED');
  assert.equal(history.rows.at(-1).phase,'complete');
  assert.ok(history.rows.some(r => r.backup?.bytes === 99 && r.generation === 1));
}));

for (const interruption of ['registry','reservation','directory','prepare']) {
  test('resume before Docker writes after interrupted '+interruption, async t => {
    const stateDir=await mkdtemp(join(tmpdir(),'sample-intent-'));
    t.after(() => rm(stateDir,{recursive:true,force:true}));
    const vector=n => ({ram:n,cpu:n,disk:n});
    const host={stateDir,env:'local',domain:'localhost',revision:'a'.repeat(40),
      capacity:{local:{peak:vector(1),limit:vector(10),reserve:vector(1),startupMs:1000}},
      measure:async () => vector(10),recordResources:async () => assert.fail('already recorded')};
    const run={runId:'12345678-1234-4321-8123-123456789abc',owner:'alice',generation:1,env:'local',state:'BUILDING',
      release:{images:Object.fromEntries(services.map(s => [s,'example/image@sha256:'+'a'.repeat(64)]))}};
    const project=projectSpec(run,host);
    run.resources=[];
    const record=async (_,resources) => { run.resources=resources; };
    if (interruption==='registry') {
      await assert.rejects(projectDriver(host).provision(run,async () => { throw new Error('registry'); }),/registry/);
    } else if (interruption==='reservation') {
      run.resources=project.resources;
      admit(project,vector(10));
    } else {
      host.onPhase=async () => { throw new Error('prepare'); };
      await assert.rejects(projectDriver(host).provision(run,record),/prepare/);
      delete host.onPhase;
      if (interruption==='directory') await unlink(join(project.directory,'journal.jsonl'));
      const foreignPath=join(project.directory,'unrelated');
      await writeFile(foreignPath,'foreign');
      await assert.rejects(projectDriver(host).resume(run),/UNOWNED_PROJECT/);
      await unlink(foreignPath);
    }
    let foreign=true, launches=0, seeds=0;
    host.docker=async (_,args) => {
      if (args[0]==='compose') {
        if (args.includes('config')) return JSON.stringify({
          networks:{default:{internal:true,name:project.network}},
          volumes:project.volumes.map(name => ({name})),
          services:Object.fromEntries(services.map(key => [key,{image:run.release.images[key],labels:project.labels}])),
        });
        if (args.includes('up')) { launches++; return ''; }
        if (args.includes('exec')) {
          seeds++;
          return JSON.stringify({runId:run.runId,generation:1,catalog:'a'.repeat(64)});
        }
        assert.fail('unexpected compose operation');
      }
      assert.equal(args[1],'ls');
      return foreign && args[0]==='volume' && args.includes('name='+project.name) ? project.volumes[0] : '';
    };
    if (interruption!=='registry') await assert.rejects(projectDriver(host).resume(run),/UNOWNED_PROJECT/);
    foreign=false;
    if (interruption==='registry') await projectDriver(host).provision(run,record);
    else await projectDriver(host).resume(run);
    assert.equal(launches,1);
    assert.equal(seeds,1);
  });
}
