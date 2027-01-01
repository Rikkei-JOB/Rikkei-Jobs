import test from 'node:test';
import assert from 'node:assert/strict';
import { withRunProjects } from '../support/stack.mjs';
import { sample } from '../support/measure.mjs';

test('two isolated projects reach health and cannot reach the other database', async t => {
  const start = Date.now();
  const phases = new Map();
  const peaks = {};
  const tasks = new Map();
  const gaps = {};
  const times = {};
  const timers = new Map();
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
    (times[name] ??= {})[phase] = Date.now()-start;
    phases.set(name, phase);
    if (phase === 'startup') {
      const timer = setInterval(() => {
        if (tasks.has(name)) return;
        const key = name + '/' + phases.get(name);
        tasks.set(name, measure(name).catch(() => {
          gaps[key] = (gaps[key] ?? 0) + 1;
          t.diagnostic('Docker sample unavailable ' + key);
        }).finally(() => tasks.delete(name)));
      }, 3000);
      timers.set(name, timer);
      t.after(() => clearInterval(timer));
    } else if (phase === 'seed' || phase === 'verified') {
      if (phase === 'verified') {
        clearInterval(timers.get(name));
        await tasks.get(name);
      }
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
    t.diagnostic('CAPACITY_METRICS ' + JSON.stringify({ peaks, gaps, times, budget: projects[0].project.capacity }));
  }, onPhase, { size: process.env.ACCEPTANCE_SIZE ?? 'compact' });
});
