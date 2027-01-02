import assert from 'node:assert/strict';
import test from 'node:test';
import { randomUUID } from 'node:crypto';
import { mkdtemp, rm, readFile, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { projectSpec, provision, services, currentRelease } from '../src/runs/project.mjs';
import { admit, releaseReservation } from '../src/runs/capacity.mjs';

const run = {
  runId: randomUUID(), generation: 1, owner: 'a', env: 'local', state: 'BUILDING',
  release: { images: Object.fromEntries(services.map(s => [s, s + '@sha256:' + 'a'.repeat(64)])) },
};
const peak = { ram: 10, disk: 20, cpu: 3 };
const limit = { ram: 21, disk: 41, cpu: 7 };
const capacity = { local: { peak, limit, reserve: { ram: 1, disk: 1, cpu: 1 }, startupMs: 5000 } };
const host = { env: 'local', capacity, stateDir: tmpdir(), domain: 'test.example' };
const intersection = (a,b) => a.filter(item => b.includes(item));

test('twoProjects', async () => {
  const a = projectSpec(run, host);
  for (const b of [projectSpec({ ...run, generation: 2 }, host), projectSpec({ ...run, runId: randomUUID() }, host)]) {
    assert.equal(intersection(a.volumes,b.volumes).length,0);
    for (const key of ['name', 'network', 'directory', 'dbUser']) assert.notEqual(a[key], b[key]);
  }
  const template = await readFile(new URL('../compose.run.yaml', import.meta.url), 'utf8');
  const publishedDbPorts = template.split('  postgres:\n').at(-1).split('  mailhog:')[0].match(/ports:/g) ?? [];
  assert.doesNotMatch(template, /container_name:|external: true|network_mode:|^ +ports:/m);
  assert.match(template, /internal: true/);
  assert.deepEqual(publishedDbPorts,[]);
  for (const change of [{ runId: '../' }, { generation: 0 }, { release: { images: {} } }, { env: 'demo' }]) {
    assert.throws(() => projectSpec({ ...run, ...change }, host));
  }
});

test('missing evidence or inadequate capacity for two fails before any spawn', async t => {
  const stateDir = await mkdtemp(join(tmpdir(), 'sample-deny-'));
  t.after(() => rm(stateDir, { recursive: true, force: true }));
  let spawnCount = 0;
  for (const available of [undefined, {}, { ...limit, ram: 20 }, { ...limit, disk: 40 }, { ...limit, cpu: 6 }]) {
    await assert.rejects(provision(run, { ...host, stateDir, recordResources: async () => {}, measure: async () => available,
      docker() { spawnCount++; } }), /CAPACITY/);
  }
  assert.throws(() => admit(projectSpec(run, { ...host, capacity: {} }), limit), /CAPACITY/);
  assert.equal(spawnCount,0);
});

test('atomic reservations count a retained generation and survive concurrent launch', async t => {
  const stateDir = await mkdtemp(join(tmpdir(), 'sample-capacity-'));
  t.after(() => rm(stateDir, { recursive: true, force: true }));
  const projects = [1,2,3].map(generation => projectSpec({ ...run, generation }, { ...host, stateDir }));
  const result = await Promise.allSettled(projects.map(p => Promise.resolve().then(() => admit(p, limit))));
  assert.equal(result.filter(r => r.status === 'fulfilled').length, 2);
  const denied = projects[result.findIndex(r => r.status === 'rejected')];
  await assert.rejects(async () => admit(denied, limit), /CAPACITY/);
  const retained = projects.find(p => p !== denied);
  await releaseReservation(retained);
  await admit(denied, limit);
});

test('read release from the deployment record and reject mutable tags', async t => {
  const stateDir = await mkdtemp(join(tmpdir(), 'sample-release-'));
  t.after(() => rm(stateDir, { recursive: true, force: true }));
  const revision = 'f'.repeat(40);
  const images = structuredClone(run.release.images);
  const publish = () => writeFile(join(stateDir, 'current.json'), JSON.stringify({ images, git_sha: revision }));
  await publish();
  assert.deepEqual(await currentRelease(stateDir, images), { images, revision });
  await assert.rejects(currentRelease(stateDir, {}), /INVALID_RELEASE/);
  images.web = 'web:latest';
  await publish();
  await assert.rejects(currentRelease(stateDir, run.release.images), /INVALID_RELEASE/);
});

test('concurrent stale meter readings cannot overbook RAM even with a larger configured limit', async t => {
  const stateDir = await mkdtemp(join(tmpdir(), 'sample-meter-'));
  t.after(() => rm(stateDir, { recursive: true, force: true }));
  const policy = { ...capacity.local, limit: { ram: 100, disk: 100, cpu: 100 } };
  const project = generation => projectSpec({ ...run, generation },
    { ...host, stateDir, capacity: { local: policy } });
  admit(project(1), limit);
  admit(project(2), limit);
  assert.throws(() => admit(project(3), { ...policy.limit, ram: 21 }), /CAPACITY_INSUFFICIENT_RAM/);
  assert.throws(() => admit(project(1), policy.limit), /CAPACITY_CONFLICT/);
});
