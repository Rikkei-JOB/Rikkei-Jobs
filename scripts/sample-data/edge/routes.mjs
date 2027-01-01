import { randomUUID } from 'node:crypto';
import { chmod, lstat, mkdir, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { setTimeout as delay } from 'node:timers/promises';
import { request } from 'node:http';
import { authorize } from '../src/runs/auth.mjs';
import { projectSpec, projectCommands, dockerCommand, services } from '../src/runs/project.mjs';
import { sessions } from './session.mjs';

/** @import { Host, Project } from '../src/runs/project.mjs' */
/** @import { Run } from '../src/runs/registry.mjs' */
/** @import { RunActor } from '../src/runs/auth.mjs' */
/** @typedef {Host & {
 * access:(run:Run)=>Promise<{actor:RunActor, run:Run, hash:string}>,
 * proxy:(action:'add'|'remove', project:Project, port?:number)=>Promise<void>
 * }} RouteHost */
const root = fileURLToPath(new URL('../', import.meta.url));
/** @param {string} source @param {string} target */
const mount = (source, target) => ['--mount', 'type=bind,src=' + source.replaceAll('\\','/') + ',dst=' + target + ',readonly'];
/** @param {Project} project */
const labels = project => ({ ...project.labels, 'jobs.sample.edge': project.name });
/** @param {Project} p */
const names = p => ({ edge: p.name + '-edge', network: p.name + '-ingress', directory: join(p.directory, 'grant') });

/** @param {(args:string[])=>Promise<string>} docker
 * @param {Project} project @param {'container'|'network'} type @param {string} name */
async function owned(docker, project, type, name) {
  const ids = await docker([type, 'ls', ...(type === 'container' ? ['-a'] : []),
    '--filter','name=^/?' + name + '$','--format','{{.ID}}']);
  if (!ids) return false;
  const [info] = JSON.parse(await docker([type,'inspect',name]));
  const actual = type === 'container' ? info.Config.Labels : info.Labels;
  if (!Object.entries(labels(project)).every(([key,value]) => actual?.[key] === value)) throw new Error('UNOWNED_ROUTE');
  return info;
}

/** @param {string} origin @param {number} port @returns {Promise<void>} */
function probe(origin, port) {
  return new Promise((resolve, reject) => {
    const req = request({ host: '127.0.0.1', port, path: '/', headers: { Host: new URL(origin).host },
      timeout: 6000 }, res => {
      res.resume();
      if (res.statusCode === 401) resolve();
      else reject(new Error('EDGE_UNAVAILABLE'));
    });
    req.on('error', reject).on('timeout', () => req.destroy()).end();
  });
}

// Serialize publication and withdrawal with the host routing lock. Withdraw
// before changing READY, permissions, or tester credentials, including recovery.
/** @param {RouteHost} host */
export function routeManager(host) {
  /** @param {string[]} args */
  const docker = (args, input = '') => (host.docker ?? dockerCommand)({}, args, input);
  /** @param {Run} run */
  async function unpublishRoute(run) {
    const project = projectSpec(run, host);
    const { edge, network, directory } = names(project);
    const current = await owned(docker,project,'container',edge);
    await rm(join(directory, 'ready'), { force: true });
    // Hold the loopback port until every public route has been withdrawn.
    // On reload failure leave the revoked edge and bridge for a safe retry.
    if (run.env !== 'local') await host.proxy('remove',project);
    if (current) {
      if (current.State.Running) await docker(['stop','--timeout','65',current.Id]);
      const [stopped] = JSON.parse(await docker(['inspect',current.Id]));
      if (stopped.State.ExitCode === 137) throw new Error('EDGE_DRAIN_TIMEOUT');
      await docker(['rm',current.Id]);
    }
    const bridge = await owned(docker,project,'network',network);
    if (bridge) await docker(['network','rm',bridge.Id]);
  }

  /** @param {Run} run */
  async function publishRoute(run) {
    const project = projectSpec(run, host);
    const { edge, network, directory } = names(project);
    const { actor, run: current, hash } = await host.access(run);
    authorize(actor, current, 'open');
    if (actor.subject !== run.owner || current.owner !== run.owner || current.env !== run.env
        || current.runId !== run.runId || current.generation !== run.generation
        || current.digest !== run.digest || run.state !== 'READY') throw new Error('STALE_ROUTE');
    sessions({ ...current, origin: project.origin }, hash);
    const { checkOwnership, compose } = await projectCommands(project, host);
    await checkOwnership();
    const running = (await compose(['ps','--status','running','--services'])).split(/\s+/);
    if (running.length !== services.length || !services.every(name => running.includes(name))) {
      throw new Error('INCOMPLETE_PROJECT');
    }
    if (await owned(docker,project,'network',network) || await owned(docker,project,'container',edge)) throw new Error('EDGE_EXISTS');
    await mkdir(directory, { recursive: true, mode: 0o755 });
    if (!(await lstat(directory)).isDirectory()) throw new Error('INVALID_GRANT');
    // The project parent stays 0700. Only the marker is mounted for UID 10001.
    await chmod(directory, 0o755);
    const tags = Object.entries(labels(project)).flatMap(([k,v]) => ['--label',k + '=' + v]);
    try {
      await docker(['network','create',...tags,network]);
      await docker(['run','-d','--name',edge,...tags,'--network',network,'--network',project.network,
        '--pull','never','--user','10001:10001','--cap-drop','ALL','--security-opt','no-new-privileges',
        '--memory','128m','--cpus','0.4','--read-only','--tmpfs','/tmp:noexec,nosuid,size=4m',
        '--publish','127.0.0.1::8080',...mount(join(root,'edge'),'/tool/edge'),
        ...mount(join(root,'node_modules','bcryptjs'),'/tool/node_modules/bcryptjs'),...mount(directory,'/grant'),
        project.images.IMAGE_RUNNER,'node','/tool/edge/server.mjs']);
      const port = Number((await docker(['port',edge,'8080/tcp'])).match(/^127\.0\.0\.1:(\d+)$/)?.[1]);
      if (!port) throw new Error('EDGE_NOT_LOCAL');
      const origin = run.env === 'local' ? 'http://' + project.name + '.localhost:' + port : project.origin;
      const grant = randomUUID();
      const accounts = current.snapshot.items.filter(i => ['hr','candidate','staff','mentor'].includes(i.kind))
        .map(({ data: { id, email, role, lmsCode } }) => ({ id, email, role, lmsCode }));
      const config = { runId: run.runId, generation: run.generation, owner: run.owner, state: 'READY',
        hash, grant, accounts, origin, upstreamOrigin: project.origin };
      await docker(['exec','-i',edge,'sh','-ec','umask 077; cat > /tmp/input; mv /tmp/input /tmp/config'],
        JSON.stringify(config));
      await writeFile(join(directory,'ready'),grant,{ flag: 'wx', mode: 0o644 });
      await chmod(join(directory,'ready'), 0o644);
      for (let i = 0; ; i++) {
        try { await probe(origin, port); break; } catch {
          if (i >= 10) throw new Error('EDGE_UNAVAILABLE');
          await delay(300);
        }
      }
      if (run.env !== 'local') await host.proxy('add',project,port);
      return origin;
    } catch (err) {
      await unpublishRoute(run);
      throw err;
    }
  }
  return { publishRoute, unpublishRoute };
}
