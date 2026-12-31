import { createHash, randomBytes } from 'node:crypto';
import { execFile } from 'node:child_process';
import { mkdir, writeFile, readFile, appendFile } from 'node:fs/promises';
import { join, isAbsolute } from 'node:path';
import { fileURLToPath } from 'node:url';
import bcrypt from 'bcryptjs';
import { runIdPattern } from '../request.mjs';
import { admit } from './capacity.mjs';

/** @import { Run, Resource } from './registry.mjs' */
/** @import { Budget, Measurements } from './capacity.mjs' */
/**
 * @typedef {ReturnType<typeof projectSpec>} Project
 * @typedef {Record<string,string>} Variables
 * @typedef {{stateDir:string, domain:string, env:string, capacity:Record<string,Budget>}} Target
 * @typedef {Target & {revision:string, measure:(p:Project)=>Promise<Measurements>,
 *   recordResources:(run:Run, receipts:Resource[])=>Promise<unknown>, docker?:typeof dockerCommand,
 *   onPhase?:(p:Project,phase:string)=>Promise<void>}} Host
 */
const root = fileURLToPath(new URL('../../', import.meta.url));
export const java = ['api-gateway', 'identity-service', 'profile-service', 'recruitment-service',
  'learning-service', 'company-service', 'internship-service', 'assessment-service', 'ai-service'];
export const services = [...java, 'web', 'mock', 'postgres', 'mailhog', 'runner'];
const pinned = /^[a-z0-9][a-z0-9./_:-]*@sha256:[a-f0-9]{64}$/;

// Use under the deploy lock when reserving a new generation. Resets use
// run.release from C1, even after the host has moved to a newer release.
/** @param {string} stateDir @param {Variables} infrastructure */
export async function currentRelease(stateDir, infrastructure) {
  const { images, git_sha: revision } = JSON.parse(await readFile(join(stateDir, 'current.json'), 'utf8'));
  if (!/^[a-f0-9]{40}$/.test(revision)) throw new Error('INVALID_REVISION');
  const release = Object.fromEntries(services.map(key => {
    const image = ['postgres', 'mailhog', 'runner'].includes(key) ? infrastructure[key] : images?.[key];
    if (typeof image !== 'string' || !pinned.test(image)) throw new Error('INVALID_RELEASE_' + key);
    return [key, image];
  }));
  return { images: release, revision };
}

const secret = () => randomBytes(32).toString('hex');
/** @param {string} name */
const imageKey = name => 'IMAGE_' + name.toUpperCase().replaceAll('-', '_');

/** @param {Run} run @param {Target} host */
export function projectSpec(run, host) {
  const { runId, generation, owner, env } = run;
  if (env !== host.env || typeof host.domain !== 'string' || !owner || !isAbsolute(host.stateDir) || !runIdPattern.test(runId)
      || runId !== runId.toLowerCase() || !Number.isSafeInteger(generation) || generation < 1
      || generation > 2147483647 || !/^[a-z0-9][a-z0-9.-]+$/.test(host.domain)) throw new Error('INVALID_PROJECT');
  const name = 'jobs-' + runId + '-g' + generation;
  const directory = join(host.stateDir, 'runs', name);
  const network = name + '_default';
  const volumes = ['database', 'mock', 'profile_files', 'company_uploads', 'recruitment_cvs']
    .map(key => name + '_' + key);
  /** @type {Variables} */
  const images = {};
  for (const service of services) {
    const image = run.release.images[service];
    if (typeof image !== 'string' || !pinned.test(image)) {
      throw new Error('INVALID_RELEASE_' + service);
    }
    images[imageKey(service)] = image;
  }
  const dbUser = 'run_' + runId.replaceAll('-', '') + '_' + generation;
  const origin = 'https://' + name + '.' + host.domain;
  const labels = { 'jobs.sample.run': runId, 'jobs.sample.generation': String(generation),
    'jobs.sample.owner': createHash('sha256').update(owner).digest('hex') };
  const resources = [
    { kind: 'project', name }, { kind: 'network', name: network }, { kind: 'directory', name: directory },
    { kind: 'database', name: name + '/jobs' }, { kind: 'log', name: join(directory, 'journal.jsonl') },
    { kind: 'reservation', name },
    { kind: 'edge', name: name + '-edge' }, { kind: 'ingress', name: name + '-ingress' },
    { kind: 'route', name: origin },
    ...volumes.map(name => ({ kind: 'volume', name })),
    ...services.flatMap(service => ['container', 'log'].map(kind => ({ kind, name: name + '-' + service + '-1' }))),
    ...['interview', 'learning-refresh', 'job-auto-close', 'search-warm', 'seed'].map(task => ({ kind: 'task', name: name + '/' + task })),
    ...['recruitment-outbox', 'mailhog'].map(queue => ({ kind: 'queue', name: name + '/' + queue })),
  ];
  return { name, runId, generation, labels, resources, network, volumes, directory, dbUser, origin, images,
    stateDir: host.stateDir, capacity: host.capacity?.[env] };
}

/** @param {Project} project @param {string} revision @returns {Promise<Variables>} */
async function credentials(project, revision) {
  if (!/^[0-9a-f]{40}$/.test(revision)) throw new Error('INVALID_REVISION');
  const password = secret();
  const staff = secret();
  return {
    ...project.images, RUN_ID: project.runId, GENERATION: String(project.generation),
    RUN_ORIGIN: project.origin, OWNER_HASH: project.labels['jobs.sample.owner'], REVISION: revision,
    DB_USER: project.dbUser, DB_SECRET: secret(), SERVICE_SECRET: secret(), TOKEN_SECRET: secret(),
    CATALOG_SECRET: secret(), EVAL_SECRET: secret(), LMS_SECRET: secret(), SAMPLE_PASSWORD: password,
    STAFF_PASSWORD: staff, PORTAL_HASH: await bcrypt.hash(password, 10), STAFF_HASH: await bcrypt.hash(staff, 10),
  };
}

// Only fixed Compose arguments and trusted project paths reach the child.
// Never propagate caller Compose settings, application secrets or raw output.
/** @param {Variables} env @param {string[]} args @returns {Promise<string>} */
export function dockerCommand(env, args, input = '') {
  /** @type {Variables} */
  const inherited = {};
  for (const key of ['PATH', 'HOME', 'USERPROFILE', 'SystemRoot', 'ProgramFiles', 'ProgramData', 'APPDATA',
    'LOCALAPPDATA', 'TEMP', 'TMP', 'PATHEXT', 'XDG_RUNTIME_DIR']) {
    if (process.env[key]) inherited[key] = process.env[key];
  }
  return new Promise((resolve, reject) => {
    const child = execFile('docker', args, { cwd: root, env: { ...inherited, ...env }, windowsHide: true,
      timeout: 600000, maxBuffer: 4194304 }, (err, out, stderr) => {
      if (!err) return resolve(out.trim());
      const code = stderr.match(/(?:RUN_ERROR_)([A-Z0-9_]+)/)?.[1]
        ?? stderr.match(/jobs-[a-f0-9-]+-g\d+-([a-z-]+)-1 (?:is unhealthy|exited)/)?.[1];
      reject(new Error('PROJECT_FAILED_' + (code ?? args[0])));
    });
    child.stdin?.on('error', () => {});
    child.stdin?.end(input);
  });
}

/** @param {Project} project @param {Host} host */
export async function projectCommands(project, host) {
  const env = JSON.parse(await readFile(join(project.directory, 'private.json'), 'utf8'));
  if (env.RUN_ID !== project.runId || env.GENERATION !== String(project.generation)
      || env.OWNER_HASH !== project.labels['jobs.sample.owner'] || env.DB_USER !== project.dbUser
      || !Object.entries(project.images).every(([key, value]) => env[key] === value)) {
    throw new Error('STALE_RUN');
  }
  /** @param {string[]} args */
  const docker = (args, input = '') => (host.docker ?? dockerCommand)(env, args, input);
  /** @param {string[]} args */
  const compose = (args, input = '') => docker(['compose', '--env-file', join(project.directory, 'empty.env'),
    '-f', 'compose.run.yaml', '-p', project.name, ...args], input);
  async function checkOwnership(fresh = false) {
    for (const type of ['container', 'network', 'volume']) {
      if (fresh) {
        const names = project.resources.filter(r => r.kind === type).map(r => r.name);
        const existing = await docker([type, 'ls', ...(type === 'container' ? ['-a'] : []),
          '--format', type === 'container' ? '{{.Names}}' : '{{.Name}}', '--filter', 'name=' + project.name]);
        if (existing.split(/\s+/).some((/** @type {string} */ name) => names.includes(name))) {
          throw new Error('PROJECT_EXISTS');
        }
      }
      const ids = await docker([type, 'ls', ...(type === 'container' ? ['-a'] : []),
        '-q', '--filter', 'label=com.docker.compose.project=' + project.name]);
      if (!ids) continue;
      if (fresh) throw new Error('PROJECT_EXISTS');
      const fmt = type === 'container' ? '.Config.Labels' : '.Labels';
      const lines = await docker([type, 'inspect', '--format', '{{json ' + fmt + '}}', ...ids.split(/\s+/)]);
      for (const line of lines.split(/\r?\n/)) {
        const labels = JSON.parse(line);
        if (!Object.entries(project.labels).every(([k,v]) => labels[k] === v)) throw new Error('UNOWNED_PROJECT');
      }
    }
  }
  /** @param {string} script @param {object} input */
  const runner = (script, input) => compose(['exec', '-T', '-u', '10001:10001', 'runner',
    'node', script, project.runId, String(project.generation)], JSON.stringify(input));
  return { compose, docker, checkOwnership, runner };
}

/** @param {Run} run @param {Host} host */
export async function provision(run, host) {
  const project = projectSpec(run, host);
  if (run.state !== 'BUILDING') throw new Error('STALE_RUN');
  const { startupMs } = admit(project, await host.measure?.(project));
  // Record intent before any Docker write. Recovery retains the reservation
  // on failure and reconciles the actual resources under the same run lock.
  await host.recordResources(run, project.resources);
  await mkdir(join(host.stateDir, 'runs'), { recursive: true, mode: 0o700 });
  await mkdir(project.directory, { mode: 0o700 });
  /** @param {string} phase */
  const log = async phase => {
    const event = { runId: run.runId, generation: run.generation, phase, time: Date.now() };
    await appendFile(join(project.directory, 'journal.jsonl'), JSON.stringify(event) + '\n', { mode: 0o600 });
    await host.onPhase?.(project, phase);
  };
  await log('prepare');
  const env = await credentials(project, host.revision);
  await writeFile(join(project.directory, 'private.json'), JSON.stringify(env), { flag: 'wx', mode: 0o600 });
  await writeFile(join(project.directory, 'empty.env'), '', { flag: 'wx', mode: 0o600 });
  const { compose, checkOwnership } = await projectCommands(project, host);
  await checkOwnership(true);
  const config = JSON.parse(await compose(['config', '--format', 'json']));
  if (Object.keys(config.networks).length !== 1 || config.networks.default.external
      || Object.keys(config.volumes).length !== project.volumes.length
      || !Object.values(config.volumes).every(v => !v.external && project.volumes.includes(v.name))
      || !config.networks.default.internal || config.networks.default.name !== project.network
      || Object.keys(config.services).length !== services.length
      || !services.every(key => {
        const service = config.services[key];
        return service?.image === env[imageKey(key)] && !service.container_name && !service.ports?.length
          && Object.entries(project.labels).every(([k,v]) => service.labels[k] === v);
      })) throw new Error('UNSAFE_PROJECT');
  await log('startup');
  await compose(['up', '-d', '--pull', 'never', '--no-build', '--wait', '--wait-timeout',
    String(Math.ceil(startupMs / 1000))]);
  await checkOwnership();
  await log('seed');
  const receipt = JSON.parse(await compose(['exec', '-T', '-u', '10001:10001', 'runner',
    'sh', '/tool/run-project.sh', project.runId, String(project.generation)],
  JSON.stringify({ ...run, resources: project.resources })));
  if (receipt.runId !== project.runId || receipt.generation !== project.generation
      || !/^[0-9a-f]{64}$/.test(receipt.catalog)) throw new Error('INVALID_RECEIPT');
  await writeFile(join(project.directory, 'catalog.json'), JSON.stringify(receipt), { flag: 'wx', mode: 0o600 });
  await log('verified');
  return project.resources;
}

/** @param {Host} host @returns {{provision: (run:Run) => Promise<Resource[]>}} */
export function projectManager(host) {
  return { provision: run => provision(run, host) };
}
