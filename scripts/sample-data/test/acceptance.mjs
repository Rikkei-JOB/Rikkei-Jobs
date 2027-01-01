import { spawnSync } from 'node:child_process';
import { quotas, groups } from '../src/quotas.mjs';
import { fileURLToPath } from 'node:url';

const size = /^--size=(compact|full)$/.exec(process.argv[2])?.[1];
if (!size || process.argv.length !== 3) {
  console.error('Usage: node scripts/sample-data/test/acceptance.mjs --size=compact|full');
  process.exit(2);
}

const started = Date.now();
const report = { size, started: new Date(started), localOnly: true, evidence: {}, criteria: {},
  limits: ['No EC2 writes, real credentials, outbound providers, DNS/TLS or live Actions.',
    'Docker samples exclude image layers, logs and host overhead. Short spikes can escape sampling.'] };
const cwd = fileURLToPath(new URL('../../../', import.meta.url));
const tests = 'scripts/sample-data/test/';
const env = { ...process.env, FORCE_COLOR: '0', ACCEPTANCE_SIZE: size };
delete env.SAMPLE_RUNS;
delete env.SAMPLE_BASE_URL;
delete env.SAMPLE_FIXTURE_ID;

function check(name, command, args, validate, directory = cwd) {
  const start = Date.now();
  console.error('Running', name, new Date(start).toISOString());
  const data = report.evidence[name] = { ok: false };
  const result = spawnSync(command, args, { env, cwd: directory, encoding: 'utf8', windowsHide: true, maxBuffer: 16*1024*1024 });
  data.ms = Date.now() - start;
  data.exit = result.status;
  // Never forward raw test output containing auth, environment or business records.
  if (result.status !== 0) {
    data.locations = [...new Set(result.stdout?.match(/[a-z-]+\.(?:test\.mjs|spec\.ts|ts|mjs):\d+/gi) ?? [])];
    throw new Error(name + '_FAILED');
  }
  validate(result.stdout, data);
  data.ok = true;
  console.error('Passed', name, data.ms, 'ms');
}

function node(name, files, required, validate = () => {}, flags = []) {
  check(name, process.execPath, ['--test', '--test-reporter=tap', '--test-concurrency=1',
    ...flags, ...files.map(f => tests + f + '.test.mjs')], (text, data) => {
    data.tests = Number(/^# tests (\d+)/m.exec(text)?.[1]);
    if (!data.tests || !/^# skipped 0\s*$/m.test(text) || !/^# todo 0\s*$/m.test(text) ||
        Number(/^# pass (\d+)/m.exec(text)?.[1]) !== data.tests ||
        required.some(title => !text.includes(' - ' + title))) throw new Error(name + '_MISSING_TEST');
    validate(text, data);
  });
}

try {
  const { remaining } = await import('./support/criteria.mjs');
  remaining({ report, node, check, tests, size });
  node('shared', ['live/shared'], ['allRoles ' + size, 'logins and PDF ownership', 'browser flows'], (text, data) => {
    const metrics = JSON.parse(/SHARED_METRICS (\{[^\n]+\})/.exec(text)?.[1] ?? '{}');
    data.pdfs = size === 'full' ? 1000 : 100;
    data.logins = size === 'full' ? 1056 : 116;
    if (!text.includes(size + ' readable PDFs ' + data.pdfs) || !text.includes(size + ' logins ' + data.logins) ||
        !text.includes('plus six baseline accounts') || !/\b7 passed\b/.test(text) || /\d+ skipped/.test(text) ||
        !metrics.version || !metrics.anchor || !(metrics.seedMs > 0 && metrics.repeatMs > 0) ||
        metrics.groups?.shared?.staff !== 1 ||
        groups.some((group,i) => Object.entries(quotas[size]).some(([kind, values]) =>
          metrics.groups[group]?.[kind] !== values[i])) || metrics.size !== size || !(metrics.resources > 0 && metrics.bytes > 0)) {
      throw new Error('SHARED_EVIDENCE_MISSING');
    }
    Object.assign(data, metrics);
  }, ['--test-name-pattern=^allRoles ' + size + '$']);
  report.criteria[1] = 'shared';
  report.criteria[2] = 'shared, access';
  report.criteria[7] = 'shared, independent';
  if (Object.keys(report.criteria).length !== 7 || !Object.values(report.criteria).every(Boolean)) {
    throw new Error('INCOMPLETE');
  }
} catch (error) {
  for (let i = 1; i <= 7; i++) report.criteria[i] ??= false;
  report.error = /^[A-Za-z_]+$/.test(error.message) ? error.message : 'INVALID_EVIDENCE';
  process.exitCode = 1;
} finally {
  console.log(JSON.stringify({ ...report, elapsedMs: Date.now() - started, exit: process.exitCode ?? 0 }));
}
