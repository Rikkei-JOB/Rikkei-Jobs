import { dockerCommand } from '../../src/runs/project.mjs';

function mib(value) {
  const [, number, unit] = /([0-9.]+)([a-zA-Z]+)/.exec(value);
  return Number(number) * ({ B: 1/1048576, KiB: 1/1024, MiB: 1, GiB: 1024 })[unit];
}

export async function sample(name, includeEdge = false) {
  const docker = (...args) => dockerCommand({}, args);
  const ids = await docker('ps', '-q', '--filter', 'label=com.docker.compose.project=' + name);
  if (!ids) throw new Error('NO_RUNNING_CONTAINERS');
  const containers = ids.split(/\s+/);
  if (includeEdge) {
    const edge = await docker('ps', '-q', '--filter', 'label=jobs.sample.edge=' + name);
    if (!edge || containers.length !== 14) throw new Error('INCOMPLETE_STACK');
    containers.push(edge);
  }
  const stats = await docker('stats', '--no-stream', '--format', '{{.MemUsage}}|{{.CPUPerc}}', ...containers);
  const totals = { ramMiB: 0, cores: 0, diskMiB: 0 };
  for (const line of stats.split(/\r?\n/)) {
    const [ram, cpu] = line.split('|');
    totals.ramMiB += mib(ram);
    totals.cores += parseFloat(cpu)/100;
  }
  const layers = await docker('inspect', '--size', '--format', '{{.SizeRw}}', ...containers);
  totals.diskMiB = layers.split(/\s+/).reduce((sum, bytes) => sum + Number(bytes)/1048576, 0);
  for (const [service, path] of [['runner','/data'],['postgres','/var/lib/postgresql/data']]) {
    const kb = await docker('exec', name + '-' + service + '-1', 'du', '-sk', path);
    totals.diskMiB += parseInt(kb, 10)/1024;
  }
  return totals;
}
