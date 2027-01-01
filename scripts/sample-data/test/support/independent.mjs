import assert from 'node:assert/strict';
import { on } from 'node:events';
import { randomUUID } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import bcrypt from 'bcryptjs';
import { sample } from './measure.mjs';
import { withRunProjects } from './stack.mjs';
import { executeRun, deliver } from '../../src/runs/lifecycle.mjs';
import { projectDriver } from '../../src/runs/retirement.mjs';
import { projectSpec, projectCommands } from '../../src/runs/project.mjs';
import { runRegistry } from '../../src/runs/registry.mjs';
import { routeManager } from '../../edge/routes.mjs';
import { buildTimeline } from '../../src/domain/calendar.mjs';

const size = process.env.ACCEPTANCE_SIZE;
assert.ok(process.send && ['compact','full'].includes(size));
const requests = on(process, 'message', { close: ['disconnect'] });

async function campus(b) {
  const { catalog } = JSON.parse(await readFile(join(b.project.directory, 'catalog.json')));
  const { compose } = await b.commands();
  const script = `
    import { createCampus } from './src/campus.mjs';
    import { createHash } from 'node:crypto';
    const c = createCampus({ url:'http://mock:9000', key:process.env.CATALOG_SECRET, expectedVersion:process.argv[1] });
    const bytes = await c.snapshotCampus();
    if (!JSON.parse(bytes).catalog.users.length) throw Error();
    console.log(createHash('sha256').update(bytes).digest('hex'));
  `;
  const hash = await compose(['exec','-T','runner','node','--input-type=module','-e',script,catalog]);
  assert.match(hash,/^[a-f0-9]{64}$/);
  return hash;
}

await withRunProjects(2, async (projects, pool) => {
  const [a,b] = projects;
  const actor = run => ({ subject: run.owner, environments: ['local'], permissions: ['read','manage:run'] });
  const registry = runRegistry(pool, a.run.release);
  const credentials = new Map();
  for (const { run } of projects) {
    const password = randomUUID();
    credentials.set(run.owner, { password, hash: await bcrypt.hash(password, 10) });
  }
  const host = { ...a.host, pool, release: a.run.release,
    async onPhase(project, phase) {
      if (project.generation === 2 && phase === 'startup' && process.connected) process.send('rebuilding');
    },
    withLock: async (_,work) => work(), withRouteLock: async work => work(),
    access: async run => ({ actor: actor(run), hash: credentials.get(run.owner).hash,
      run: await registry.get(actor(run),'local',run.runId,'open') }) };
  const routes = routeManager(host);
  const next = { ...a.run, generation: 2 };
  const project = projectSpec(next,host);
  projects.push({ project, commands: () => projectCommands(project,host) });
  const call = (action, user = a.run) => executeRun(host, actor(user), { action, dryRun:false,
    runId:a.run.runId, scope:'run', env:'local', group:'all', size });
  async function fixture(run, origin) {
    const { SAMPLE_PASSWORD: business } = JSON.parse(await readFile(join(projectSpec(run,host).directory,'private.json')));
    const items = buildTimeline(structuredClone(run.snapshot.items), run.anchor);
    const { id, offerRequest } = items.find(i => i.data.scenario === 'UT-OFFER-01').data;
    return { origin, owner:run.owner, password:credentials.get(run.owner).password, business, id, offerRequest,
      hr: items.find(i => i.kind === 'hr').data.email, candidate: items.find(i => i.kind === 'candidate').data.lmsCode };
  }
  try {
    const before = await campus(b);
    await assert.rejects(registry.get(actor(b.run),'local',a.run.runId,'open'), /DENIED/);
    assert.equal((await call('reset',b.run)).exitCode, 2);
    const first = await routes.publishRoute(a.run);
    const second = await routes.publishRoute(b.run);
    if (process.connected) process.send([await fixture(a.run,first), await fixture(b.run,second)]);
    for await (const [action] of requests) {
      if (action === 'reset') {
        const concurrent = await Promise.all([sample(a.project.name,true), sample(b.project.name,true)]);
        console.log('ROUTED_METRICS',JSON.stringify(concurrent));
        // Fault the drained generation at the backup boundary. Recovery must
        // keep the same inventory and resume only via the original operation.
        const driver = projectDriver(host);
        host.driver = { ...driver, backup: async () => { throw new Error('SIMULATED_BACKUP_LOSS'); } };
        assert.equal((await call('reset')).exitCode, 5);
        const blocked = await registry.get(actor(a.run),'local',a.run.runId,'status');
        assert.equal(blocked.state,'RECOVERY_REQUIRED');
        assert.equal(blocked.lifecycle.phase,'backup');
        assert.deepEqual(blocked.resources,a.run.resources);
        await assert.rejects(registry.get(actor(a.run),'local',a.run.runId,'open'), /NOT_READY/);
        host.driver = driver;
        const after = await call('reset');
        assert.equal(after.exitCode,0);
        assert.equal(after.generation,2);
        assert.equal(after.runId,a.run.runId);
        assert.notEqual(after.origin,first);
        assert.equal(await deliver(host,actor(a.run),a.run,async () => assert.fail()),false);
        assert.equal(await campus(b),before);
        if (process.connected) process.send(await fixture(next,after.origin));
      } else {
        assert.equal(action,'clean');
        const clean = await call('clean');
        assert.equal(clean.exitCode,0);
        assert.ok(clean.bytes > 0);
        assert.equal(await campus(b),before);
        await assert.rejects(registry.get(actor(a.run),'local',a.run.runId,'open'), /NOT_READY/);
        if (process.connected) process.send('cleaned');
      }
    }
  } finally {
    for (const run of [a.run,b.run,next]) await routes.unpublishRoute(run);
  }
}, undefined, { size, alongsideReport:true });
