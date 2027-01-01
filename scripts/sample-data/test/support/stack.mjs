import { once } from 'node:events';
import { createServer } from 'node:http';
import { createRequire } from 'node:module';
import { execFile, fork } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import * as fs from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';
import pg from 'pg';
import { campusBundle, createCampus } from '../../src/campus.mjs';
import { buildManifest } from '../../src/manifest.mjs';
import { execute } from '../../src/engine/execute.mjs';
import { preflight } from '../../src/preflight.mjs';
import { adapters } from '../../src/domain/index.mjs';
import { identityCatalog } from '../../src/domain/identity.mjs';

const root = fileURLToPath(new URL('../../', import.meta.url));
const exec = promisify(execFile);
const secret = () => randomBytes(32).toString('hex');
const release = '1.0.0-SNAPSHOT';

function localEnv() {
  const env = {};
  for (const key of ['PATH', 'HOME', 'USERPROFILE', 'SystemRoot', 'ProgramFiles', 'ProgramData',
    'PATHEXT', 'APPDATA', 'LOCALAPPDATA', 'TEMP', 'TMP']) {
    if (process.env[key]) env[key] = process.env[key];
  }
  return env;
}

// Isolate Next caches, source and public config. Never load web/.env.local or a developer's running app.
async function startWeb(dir) {
  const web = join(root, '../../web');
  const cwd = join(dir, 'web');
  await fs.mkdir(cwd);
  for (const file of ['package.json', 'next.config.ts', 'postcss.config.mjs', 'tsconfig.json', 'src', 'public']) {
    await fs.cp(join(web, file), join(cwd, file), { recursive: true });
  }
  await fs.symlink(join(web, 'node_modules'), join(cwd, 'node_modules'), 'junction');
  const child = fork(fileURLToPath(import.meta.url), [], {
    cwd, env: { ...localEnv(), NODE_ENV: 'development', NEXT_TELEMETRY_DISABLED: '1', NEXT_PUBLIC_LMS_MOCK: 'true' },
    stdio: ['ignore', 'ignore', 'ignore', 'ipc'], execArgv: [],
  });
  const receive = async () => {
    const [message] = await once(child, 'message', { signal: AbortSignal.timeout(90000) });
    return message;
  };
  const close = async () => {
    if (child.exitCode === null && child.signalCode === null) {
      const stopped = once(child, 'exit');
      child.kill();
      await stopped;
    }
  };
  try {
    const origin = await receive();
    if (!/^http:\/\/127\.0\.0\.1:\d+$/.test(origin)) throw new Error('INVALID_WEB_ORIGIN');
    return {
      origin, close,
      async connect(api) {
        child.send(api);
        if (await receive() !== 'ready') throw new Error('WEB_START_FAILED');
      },
    };
  } catch (error) {
    await close();
    throw error;
  }
}

if (import.meta.main && process.send) {
  let handle;
  const server = createServer((req, res) => handle ? handle(req, res) : res.writeHead(503).end());
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  process.on('disconnect', () => process.exit());
  process.send('http://127.0.0.1:' + server.address().port);
  const [api] = await once(process, 'message');
  process.env.NEXT_PUBLIC_API_URL = api + '/api/v1';
  const next = createRequire(join(process.cwd(), 'package.json'))('next');
  const app = next({ dev: true, webpack: true, hostname: '127.0.0.1', port: server.address().port });
  await app.prepare();
  handle = app.getRequestHandler();
  process.send('ready');
}

async function fixture(rootDir, web, alongsideRuns) {
  const id = secret().slice(0, 24);
  const project = 'jobs-sample-' + id;
  const env = {
    ...localEnv(), FIXTURE_WEB: web?.origin ?? '', FIXTURE_ID: id, FIXTURE_ROOT: rootDir.replaceAll('\\', '/'),
    DB_SECRET: secret(), TOKEN_SECRET: secret(),
    SERVICE_SECRET: secret(), LMS_SECRET: secret(), CATALOG_SECRET: secret(), EVAL_SECRET: secret(),
  };
  const empty = join(rootDir, 'empty.env');
  await fs.writeFile(empty, '');
  const docker = async (...args) => {
    try {
      const { stdout } = await exec('docker', args, { cwd: root, env, windowsHide: true, timeout: 210000 });
      return stdout.trim();
    } catch (err) {
      // Never print raw container output, resolved Compose config or environment.
      const service = err.stderr?.match(/jobs-sample-[a-f0-9]+-([a-z-]+)-\d+ (?:is unhealthy|exited)/)?.[1];
      throw new Error('FIXTURE_DOCKER_FAILED_' + (service ?? args[0]));
    }
  };
  const files = ['-f', 'compose.test.yaml'];
  if (alongsideRuns) {
    const { java } = await import('../../src/runs/project.mjs');
    const override = join(rootDir, 'heap.json');
    const command = ['java', '-Xms16m', '-Xmx96m', '-XX:ActiveProcessorCount=2', '-jar', '/app.jar'];
    await fs.writeFile(override, JSON.stringify({ services: Object.fromEntries(java.map(s => [s, { command }])) }));
    files.push('-f', override);
  }
  const compose = (...args) => docker('compose', '--env-file', empty, ...files, '-p', project, ...args);
  const owned = async () => {
    for (const type of ['container', 'network', 'volume']) {
      const ids = await docker(type, 'ls', ...(type === 'container' ? ['-a'] : []),
        '-q', '--filter', 'label=com.docker.compose.project=' + project);
      if (ids) {
        const format = type === 'container' ? '.Config.Labels' : '.Labels';
        const labels = await docker(type, 'inspect', '--format', '{{index ' + format + ' "jobs.sample.fixture"}}',
          ...ids.split(/\s+/));
        if (labels.split(/\s+/).some(label => label !== id)) throw new Error('UNOWNED_FIXTURE');
      }
    }
  };
  let started = false;
  return {
    env,
    async postgres(mode, file) {
      const path = relative(join(rootDir, 'backup'), file).replaceAll('\\', '/');
      if (!/^\.partial-[a-zA-Z0-9_-]+\/database\.dump$/.test(path)) throw new Error('INVALID_DUMP_PATH');
      await compose('exec', '-T', '-e', 'PGUSER=fixture', '-e', 'PGDATABASE=jobs',
        'postgres', 'sh', '/snapshot.sh', mode, '/backup/' + path);
    },
    async up() {
      const config = JSON.parse(await compose('config', '--format', 'json'));
      for (const resource of [...Object.values(config.networks), ...Object.values(config.volumes)]) {
        if (resource.external || !resource.name.startsWith(project + '_') ||
            resource.labels['jobs.sample.fixture'] !== id) throw new Error('UNSAFE_RESOURCE');
      }
      for (const [name, service] of Object.entries(config.services)) {
        if (service.container_name || service.labels['jobs.sample.fixture'] !== id ||
            service.ports.some(p => p.host_ip !== '127.0.0.1' || p.published)) throw new Error('UNSAFE_STACK');
        for (const mount of service.volumes ?? []) {
          if (mount.target === '/app.jar' && !(await fs.stat(mount.source)).isFile()) {
            throw new Error('PACKAGE_REQUIRED_' + name);
          }
        }
      }
      await fs.access(join(root, '../../mock/node_modules/express'));
      await owned();
      started = true;
      await compose('up', '-d', '--wait', '--wait-timeout', '180');
      const states = (await compose('ps', '--format', 'json')).split(/\r?\n/).map(line => JSON.parse(line));
      const urls = {};
      for (const state of states) {
        const port = state.Publishers?.find(p => p.URL === '127.0.0.1' && p.PublishedPort);
        if (!port || state.State !== 'running') throw new Error('INVALID_FIXTURE_PORT');
        urls[state.Service] = 'http://127.0.0.1:' + port.PublishedPort;
      }
      if (!Object.keys(config.services).every(name => urls[name])) throw new Error('MISSING_SERVICE');
      return urls;
    },
    async retainReportServices() {
      await owned();
      await compose('stop', '--timeout', '5', 'profile-service', 'learning-service',
        'internship-service', 'assessment-service', 'ai-service');
    },
    async down() {
      if (!started) return;
      await owned();
      await compose('down', '--volumes', '--timeout', '3');
    },
  };
}

async function request(url, options) {
  return fetch(url, { ...options, signal: AbortSignal.timeout(10000), redirect: 'error' });
}

async function sso(gateway, lmsUserId) {
  const post = async (path, data) => {
    const response = await request(gateway + '/api/v1/auth/' + path, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(data),
    });
    if (!response.ok) throw new Error('SSO_' + response.status);
    return response.json();
  };
  const { ticket } = await post('dev/sso-ticket', { lmsUserId });
  const result = await post('sso', { ticket });
  return { ...result, userId: result.user.id };
}

export async function withStack({ kinds, web = false, alongsideRuns = false, group = 'demo', size = 'compact' }, fn) {
  const dir = await fs.mkdtemp(join(tmpdir(), 'jobs-sample-'));
  let stack, pool, browser, webDir;
  try {
    const volumes = {};
    for (const name of ['mock', 'profile_files', 'company_uploads', 'recruitment_cvs']) {
      volumes[name] = join(dir, name);
      await fs.mkdir(volumes[name]);
    }
    await fs.writeFile(join(volumes.mock, 'enrollments.json'), '[]');
    const backup = join(dir, 'backup');
    await fs.mkdir(backup);
    const script = await fs.readFile(join(root, 'scripts/snapshot.sh'), 'utf8');
    await fs.writeFile(join(dir, 'snapshot.sh'), script.replaceAll('\r\n', '\n'));
    if (web) {
      // Next resolves webpack entrypoints relative to the app. On Windows use the same drive as node_modules.
      webDir = await fs.mkdtemp(join(root, '../../jobs-test-'));
      browser = await startWeb(webDir);
    }
    stack = await fixture(dir, browser, alongsideRuns);
    const urls = await stack.up();
    pool = new pg.Pool({
      host: '127.0.0.1', port: Number(new URL(urls.postgres).port), user: 'fixture', database: 'jobs',
      password: stack.env.DB_SECRET, connectionTimeoutMillis: 5000, statement_timeout: 30000,
    });
    const campus = createCampus({ url: urls.mock, key: stack.env.CATALOG_SECRET });
    const revision = (await exec('git', ['rev-parse', 'HEAD'], { cwd: root })).stdout.trim();
    const target = {
      env: 'local', pool, release, revision, allowWrites: true,
      requiredBytes: { compact: 268435456, full: 1073741824 },
      async inspectHost() {
        const disk = await fs.statfs(dir);
        const healthy = await Promise.all(Object.entries(urls)
          .filter(([name]) => name.endsWith('-service') || name === 'api-gateway')
          .map(async ([, url]) => (await request(url + '/actuator/health/readiness')).ok));
        return {
          release, revision, writesEnabled: true, healthy: healthy.every(Boolean), internalOnly: true,
          sampleDeliveryEnabled: true, campus: 'mock', mailHost: 'mailhog', mailPort: 1025,
          mailhogHealthy: (await request(urls.mailhog + '/api/v2/messages')).ok,
          mockHealthy: (await request(urls.mock + '/mock/requests')).ok,
          meetProvider: 'mock', meetUrl: 'http://mock:9000', aiProvider: 'mock',
          volumesReady: true, availableBytes: disk.bavail * disk.bsize, backupToolsReady: true,
        };
      },
    };
    const req = { env: 'local', scope: 'shared', group, size, action: 'seed', dryRun: false };
    const failed = (await preflight(target, req)).filter(c => !c.ok);
    if (failed.length) throw new Error(failed.map(c => c.code).join(', '));
    const registry = adapters();
    const anchor = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' }).format(new Date());
    const manifest = buildManifest(req, { version: 'v1', seed: 'sample', anchor });
    manifest.items = manifest.items.filter(item => kinds ? kinds.includes(item.kind) : registry.has(item.kind));
    // Only this callback can drive the fresh stack. No public proxy or scheduled writers.
    const host = {
      target, version: manifest.version, seed: manifest.seed, today: () => anchor, buildManifest: () => manifest,
      freezeCampus: campus.freezeCampus, freezeFiles: async () => async () => {},
      freezeWriters: async () => async () => {}, withLock: (_, work) => work(),
      backup: { root: backup, volumes, snapshotCampus: campus.snapshotCampus, postgres: stack.postgres },
      files: { root: dir, ...volumes },
      internal: { urls, key: stack.env.SERVICE_SECRET, lmsKey: stack.env.LMS_SECRET, password: secret(), campus },
    };
    const run = (action, dryRun = false) => execute(host, { ...req, action, dryRun }, registry);
    const publish = async (catalog = {}, rows = []) => {
      const checked = await run('verify', true);
      if (checked.exitCode) throw new Error('VERIFY_FAILED_' + checked.conflicts[0]?.code);
      const users = await identityCatalog(pool, manifest);
      const bundle = campusBundle(manifest, { ...catalog, users }, rows);
      const release = await campus.freezeCampus();
      try {
        await campus.stageCatalog(bundle);
        await campus.activateCatalog(bundle.version);
      } finally {
        await release();
      }
    };
    const gateway = urls['api-gateway'];
    await browser?.connect(gateway);
    const browserEnv = browser && { SAMPLE_BASE_URL: browser.origin, SAMPLE_FIXTURE_ID: stack.env.FIXTURE_ID };
    await fn({ browserEnv, retainReportServices: stack.retainReportServices, pool, urls, gateway, campus, host, manifest, registry, run, publish, login: id => sso(gateway, id) });
  } finally {
    try {
      await Promise.all([browser?.close(), pool?.end()]);
    } finally {
      try {
        await stack?.down();
      } finally {
        await Promise.all([dir, webDir].filter(Boolean).map(path =>
          fs.rm(path, { recursive: true, force: true, maxRetries: 3 })));
      }
    }
  }
}

// Same closed topology and release checks as a run. Use locally packaged
// application artifacts on read-only mounts instead of pulling app images.
export async function withRunProjects(count, fn, onPhase, { size = 'compact', alongsideReport = false } = {}) {
  const { java, services, dockerCommand, projectSpec, projectCommands, provision } =
    await import('../../src/runs/project.mjs');
  const { runRegistry } = await import('../../src/runs/registry.mjs');
  const { installRegistry } = await import('../../src/store/registry.mjs');
  const { withDb } = await import('./db.mjs');
  const { scenario } = await import('../../src/scenarios.mjs');
  const assert = (await import('node:assert/strict')).default;
  const stateDir = await fs.mkdtemp(join(tmpdir(), 'jobs-project-'));
  const override = join(stateDir, 'artifact.json');
  const projects = [];
  try {
    const [node, jre, postgres, mailhog] = await Promise.all(
      ['node:24-alpine','eclipse-temurin:21-jre-alpine','postgres:16-alpine','mailhog/mailhog:v1.0.1']
        .map(tag => dockerCommand({}, ['image', 'inspect', '--format', '{{index .RepoDigests 0}}', tag])));
    const images = Object.fromEntries(services.map(key => [key,
      java.includes(key) ? jre : key === 'postgres' ? postgres : key === 'mailhog' ? mailhog : node]));
    const script = join(stateDir, 'run-project.sh');
    await fs.writeFile(script, (await fs.readFile(join(root, 'ops/run-project.sh'), 'utf8')).replaceAll('\r\n', '\n'));
    const next = await fs.readdir(join(root, '../../web/.next/standalone/.next'));
    const files = ['node_modules', 'server.js', 'package.json', ...next.map(n => '.next/' + n)];
    const artifacts = {
      runner: { volumes: [script.replaceAll('\\', '/') + ':/tool/run-project.sh:ro'] },
      mock: { working_dir: '/app', command: ['node','server.js'], volumes: ['../../mock:/app:ro'] },
      web: { working_dir: '/app', command: ['node','server.js'], environment: { HOSTNAME: '0.0.0.0' },
        volumes: [...files.map(n => '../../web/.next/standalone/' + n + ':/app/' + n + ':ro'),
          '../../web/.next/static:/app/.next/static:ro',
          '../../web/public:/app/public:ro'] },
    };
    await fs.access(join(root, '../../web/.next/standalone/server.js'));
    for (const service of java) {
      const jar = '../../server/' + (service === 'api-gateway' ? '' : 'services/') +
        service + '/target/' + service + '-' + release + '.jar';
      await fs.access(join(root, jar));
      const caps = alongsideReport ? ['-Xms16m', '-Xmx96m'] : [];
      artifacts[service] = { user: '10001:10001', command: ['java', ...caps, '-jar', '/app.jar'], volumes: [jar + ':/app.jar:ro'] };
    }
    await fs.writeFile(override, JSON.stringify({ services: artifacts }));
    const revision = (await exec('git', ['rev-parse', 'HEAD'], { cwd: root })).stdout.trim();
    // Probe inside the Linux VM on Desktop. Never use the Windows RAM total.
    const meter = 'sample-meter-' + secret().slice(0,24);
    const result = await dockerCommand({}, ['run','--rm','--name',meter,'--pull','never','--network','none',node,
      'sh','-ec', 'grep MemAvailable /proc/meminfo; nproc; df -Pk / | tail -1']);
    const [memory, cpus, filesystem] = result.split(/\r?\n/);
    const disk = await fs.statfs(stateDir);
    const limit = { ram: Number(memory.split(/\s+/)[1])*1024, cpu: Number(cpus)*1000,
      disk: Math.min(disk.bavail * disk.bsize, Number(filesystem.split(/\s+/)[3])*1024) };
    const mib = 1024 ** 2;
    const local = { peak: { ram: (alongsideReport ? 2480 : 2800)*mib, disk: 1024*mib, cpu: 6600 },
      reserve: { ram: (alongsideReport ? 256 : 512)*mib, disk: 2048*mib, cpu: 1500 }, startupMs: 210000, limit };
    await withDb(async pool => {
      await installRegistry(pool);
      const { reserve, recordResources, transition } = runRegistry(pool, { images, revision });
      const host = {
        stateDir, revision, recordResources, env: 'local', domain: 'localhost', onPhase,
        capacity: { local }, measure: async () => limit,
        docker(env, args, input) {
          if (args[0] === 'compose') args.splice(args.indexOf('-p'), 0, '-f', override);
          return dockerCommand(env, args, input);
        },
      };
      const req = { env: 'local', scope: 'run', group: 'all', size, action: 'seed',
        dryRun: false, scenario: 'UT-OFFER-01', requestId: 'fixture' };
      const anchor = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' }).format(new Date());
      const manifest = buildManifest(req, { version: 'v1', seed: 'sample', anchor });
      for (let i = 0; i < count; i++) {
        const actor = { subject: 'tester-' + i, environments: ['local'], permissions: ['manage:run', 'read'] };
        const run = await transition(await reserve(actor, req, manifest), 'RESERVED', 'BUILDING');
        assert.deepEqual(run.snapshot, scenario(req.scenario, manifest));
        const project = projectSpec(run, host);
        projects.push({ run, project, host, commands: () => projectCommands(project, host) });
      }
      const start = async p => {
        p.receipts = await provision(p.run, host);
        p.run = await transition(p.run, 'BUILDING', 'READY');
        assert.deepEqual(p.run.resources, p.receipts);
      };
      if (alongsideReport) {
        for (const p of projects) await start(p);
      } else {
        const result = await Promise.allSettled(projects.map(start));
        for (const attempt of result) if (attempt.status === 'rejected') throw attempt.reason;
      }
      await fn(projects, pool);
    });
  } finally {
    await Promise.all(projects.map(async p => {
      const commands = await p.commands().catch(err => {
        if (err.code !== 'ENOENT') throw err;
      });
      if (!commands) return;
      await commands.checkOwnership();
      await commands.compose(['down', '--volumes', '--timeout', '3']);
    }));
    await fs.rm(stateDir, { recursive: true, force: true, maxRetries: 3 });
  }
}
