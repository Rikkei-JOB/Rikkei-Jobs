import test from 'node:test';
import assert from 'node:assert/strict';
import { withRunProjects } from '../support/stack.mjs';
import { dockerCommand } from '../../src/runs/project.mjs';

function mib(value) {
  const [, number, unit] = /([0-9.]+)([a-zA-Z]+)/.exec(value);
  return Number(number) * ({ B: 1/1048576, KiB: 1/1024, MiB: 1, GiB: 1024 })[unit];
}

async function sample(name) {
  const docker = (...args) => dockerCommand({}, args);
  const ids = await docker('ps', '-q', '--filter', 'label=com.docker.compose.project=' + name);
  if (!ids) return;
  const stats = await docker('stats', '--no-stream', '--format', '{{.MemUsage}}|{{.CPUPerc}}', ...ids.split(/\s+/));
  const totals = { ramMiB: 0, cores: 0, diskMiB: 0 };
  for (const line of stats.split(/\r?\n/)) {
    const [ram, cpu] = line.split('|');
    totals.ramMiB += mib(ram);
    totals.cores += parseFloat(cpu)/100;
  }
  const layers = await docker('inspect', '--size', '--format', '{{.SizeRw}}', ...ids.split(/\s+/));
  totals.diskMiB = layers.split(/\s+/).reduce((sum, bytes) => sum + Number(bytes)/1048576, 0);
  for (const [service, path] of [['runner','/data'],['postgres','/var/lib/postgresql/data']]) {
    const kb = await docker('exec', name + '-' + service + '-1', 'du', '-sk', path);
    totals.diskMiB += parseInt(kb, 10)/1024;
  }
  return totals;
}

test('two isolated projects reach health and cannot reach the other database', async t => {
  const start = Date.now();
  const phases = new Map();
  const peaks = {};
  const tasks = new Map();
  async function measure(name) {
    const phase = phases.get(name);
    const values = await sample(name);
    if (!values) return;
    const bucket = peaks[name + '/' + phase] ??= {};
    for (const [key, value] of Object.entries(values)) {
      bucket[key] = Math.max(bucket[key] ?? 0, Math.ceil(value*100)/100);
    }
  }
  async function onPhase({name}, phase) {
    t.diagnostic(name + ' ' + phase + ' ' + (Date.now()-start) + 'ms');
    phases.set(name, phase);
    if (phase === 'startup') {
      const timer = setInterval(() => {
        if (tasks.has(name)) return;
        tasks.set(name, measure(name).catch(() => {}).finally(() => tasks.delete(name)));
      }, 3000);
      t.after(() => clearInterval(timer));
    } else if (phase === 'seed' || phase === 'verified') {
      await measure(name);
    }
  }
  await withRunProjects(2, async projects => {
    for (const p of projects) {
      const { compose, docker } = await p.commands();
      const other = projects.find(row => row !== p);
      const ip = await docker(['inspect', '--format', '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}',
        other.project.name + '-postgres-1']);
      assert.match(ip, /^\d+(\.\d+){3}$/);
      const probe = 'const net=require("net");let s=net.connect(5432,process.argv[1],()=>process.exit(1));' +
        's.on("error",()=>process.exit(0));s.setTimeout(2000,()=>process.exit(0))';
      await compose(['exec', '-T', 'runner', 'node', '-e', probe, ip]);
      const states = (await compose(['ps','--format','json'])).split(/\r?\n/).map(JSON.parse);
      assert.ok(states.every(s => s.State === 'running' && !s.Publishers?.some(p => p.PublishedPort)));
      for (const phase of ['startup', 'seed', 'verified']) {
        const data = peaks[p.project.name + '/' + phase];
        assert.ok(data?.ramMiB > 0 && data.diskMiB > 0 && data.cores >= 0);
      }
    }
    t.diagnostic(JSON.stringify(peaks));
  }, onPhase);
});
