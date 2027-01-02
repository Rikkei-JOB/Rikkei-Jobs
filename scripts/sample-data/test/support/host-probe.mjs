import assert from 'node:assert/strict';
import { appendFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { join } from 'node:path';
import { deployLock, scopeLock } from '../../src/host.mjs';

const stateDir = process.env.TEST_DIR;
const host = { stateDir, env: 'local' };
const file = join(stateDir, 'started');
const start = async () => appendFileSync(file, 'started\n');
appendFileSync(file, '');
const run = id => ({scopeId: id, generation: 1});
const a = run('11111111-1111-1111-1111-111111111111');
const b = run('22222222-2222-2222-2222-222222222222');
const create = {owner:'tester',requestId:'abc'};
function blocked() {
  assert.notEqual(spawnSync('flock', ['-n',join(stateDir,'deploy.lock'),'true']).status, 0);
}
if (process.argv[2] === 'denied') {
  for (const scope of ['run','shared']) await assert.rejects(deployLock(host,{scope,dryRun:false},start), /LOCKED/);
} else {
  await deployLock(host,{scope:'shared',dryRun:false},async () => {
    blocked();
    await assert.rejects(deployLock(host,{scope:'run'},start), /LOCKED/);
  });
  await deployLock(host,{scope:'run'},() => scopeLock(host,create,async () => {
    await assert.rejects(scopeLock(host,create,start), /LOCKED/);
    await scopeLock(host,a,async () => {
      await start();
      blocked();
      await assert.rejects(scopeLock(host,{...a,generation:2},start), /LOCKED/);
      await deployLock(host,{scope:'run'},() => scopeLock(host,b,start));
      await assert.rejects(deployLock(host,{scope:'shared',dryRun:false},start), /LOCKED/);
    });
  }));
}
