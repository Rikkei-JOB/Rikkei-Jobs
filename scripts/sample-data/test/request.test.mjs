import assert from 'node:assert/strict';
import test from 'node:test';
import { main } from '../src/cli.mjs';
import { parseRequest } from '../src/request.mjs';

const owner = {
  subject: 'tester-01',
  environments: ['local', 'ec2', 'demo', 'staging'],
  permissions: ['read', 'write:shared', 'manage:run'],
};
const runId = '47c9b5d8-1332-4fef-a10f-ecfdbad72e1c';
const run = ['--env=ec2', '--scope=run'];

test('missingRunNeverMeansShared', () => {
  assert.throws(() => parseRequest(['reset', '--env=ec2', '--scope=run'], owner), /RUN_ID_REQUIRED/);
  for (const action of ['clean', 'status', 'verify', 'update']) {
    assert.throws(() => parseRequest([action, ...run], owner), /RUN_ID_REQUIRED/);
  }
  assert.throws(() => parseRequest(['clean', '--env=ec2', '--runId=' + runId], owner));
  assert.throws(() => parseRequest(['reset', ...run, '--runId=../shared'], owner));
  assert.equal(parseRequest(['reset', ...run, '--runId=' + runId], owner).runId, runId);
});

test('only explicit apply opts out of preview and size defaults follow the environment', () => {
  assert.equal(parseRequest(['seed', '--env=local'], owner).dryRun, true);
  assert.deepEqual(parseRequest(['seed', '--env=local'], owner), {
    action: 'seed', env: 'local', scope: 'shared', group: 'all', size: 'compact', dryRun: true,
  });
  for (const env of ['ec2', 'demo', 'staging']) {
    assert.equal(parseRequest(['status', '--env=' + env], owner).size, 'full');
  }
  assert.deepEqual(parseRequest(['update', '--env=local', '--size=full', '--group=bulk', '--apply'], owner), {
    action: 'update', env: 'local', scope: 'shared', group: 'bulk', size: 'full', dryRun: false,
  });
});

test('run creation takes a scenario and idempotency key, never an existing run ID', () => {
  const seed = ['seed', ...run];
  const scenario = '--scenario=UT-OFFER-01';
  const requestId = '--requestId=tester-01-001';
  assert.deepEqual(parseRequest([...seed, scenario, requestId], owner), {
    action: 'seed', env: 'ec2', scope: 'run', group: 'all', size: 'full', dryRun: true,
    scenario: 'UT-OFFER-01', requestId: 'tester-01-001',
  });
  assert.throws(() => parseRequest([...seed, requestId], owner), /SCENARIO_REQUIRED/);
  assert.throws(() => parseRequest([...seed, scenario], owner), /REQUEST_ID_REQUIRED/);
  for (const argv of [
    [...seed, scenario, '--requestId= '],
    [...seed, '--scenario=../outside', requestId],
    [...seed, scenario, requestId, '--runId=' + runId],
    ['seed', '--env=ec2', scenario, requestId],
    ['reset', ...run, '--runId=' + runId, scenario],
  ]) {
    assert.throws(() => parseRequest(argv, owner));
  }
});

test('anchor must be a calendar date for initial shared seed or reset', () => {
  for (const action of ['seed', 'reset']) {
    const req = parseRequest([action, '--env=local', '--anchor=2028-02-29'], owner);
    assert.equal(req.anchor, '2028-02-29');
  }
  for (const date of ['0000-01-01', '2026-02-29', '2028-02-30', '2026-04-31', '2026-13-01', '2026-2-03', '']) {
    assert.throws(() => parseRequest(['seed', '--env=local', '--anchor=' + date], owner));
  }
  const anchor = '--anchor=2028-02-29';
  for (const action of ['clean', 'update', 'status', 'verify']) {
    assert.throws(() => parseRequest([action, '--env=local', anchor], owner));
  }
  assert.throws(() => parseRequest(['reset', ...run, '--runId=' + runId, anchor], owner));
});

const malformed = [
  [], ['seed'], ['drop', '--env=local'], ['status', 'clean', '--env=ec2'], ['seed', '--env=prod'],
  ['seed', '--env=local', '--actor=other'], ['status', '--env=ec2', '--db=postgres://example.invalid'],
  ['status', '--env=local', '--env=ec2'], ['reset', ...run, '--scope=shared'],
  ['clean', '--env=local', '--scope=any'], ['clean', '--env=local', '--group=invalid'],
  ['seed', '--env=local', '--size=small'], ['seed', '--env=local', '--apply=false'],
  ['seed', '--env=local', '--dryRun=false'], ['clean', '--env=local', '--force'],
];

test('unknown options, spoofed actors, ambiguous parameters and external targets are rejected', () => {
  for (const argv of malformed) assert.throws(() => parseRequest(argv, owner));
});

test('trusted identity, environment and operation permissions are required independently', () => {
  const status = ['status', '--env=local'];
  for (const actor of [undefined, { ...owner, subject: '  ' }, { ...owner, environments: ['demo'] },
    { ...owner, permissions: [] }, { ...owner, permissions: 'read' }]) {
    assert.throws(() => parseRequest(status, actor), /DENIED/);
  }
  const reader = { ...owner, permissions: ['read'] };
  const writer = { ...owner, permissions: ['write:shared'] };
  const manager = { ...owner, permissions: ['manage:run'] };
  const shared = ['clean', '--env=ec2', '--apply'];
  const isolated = ['clean', ...run, '--runId=' + runId, '--apply'];
  assert.equal(parseRequest(status, reader).action, 'status');
  assert.equal(parseRequest(['verify', '--env=local'], reader).action, 'verify');
  assert.throws(() => parseRequest(shared, reader), /DENIED/);
  assert.throws(() => parseRequest(isolated, reader), /DENIED/);
  assert.throws(() => parseRequest(shared, manager), /DENIED/);
  assert.throws(() => parseRequest(isolated, writer), /DENIED/);
  assert.equal(parseRequest(shared, writer).scope, 'shared');
  assert.equal(parseRequest(isolated, manager).scope, 'run');
});

test('invalid arguments and denied actors never reach the executor or leak raw input', async t => {
  const execute = t.mock.fn();
  const log = t.mock.method(console, 'log', () => {});
  for (const argv of [...malformed, ['reset', ...run], ['clean', ...run, '--apply'],
    ['status', '--env=local', '--apply'], ['verify', '--env=local', '--apply'],
    ['seed', '--env=ec2', '--anchor=2026-02-29']]) {
    assert.equal(await main(argv, owner, execute), 2);
  }
  assert.equal(await main(['seed', '--env=local'], undefined, execute), 2);
  assert.equal(execute.mock.callCount(), 0);
  for (const { arguments: [json] } of log.mock.calls) {
    assert.equal(JSON.parse(json).exitCode, 2);
    assert.doesNotMatch(json, /other|postgres|example\.invalid/);
  }
});

test('reports preserve totals, metrics by kind and run metadata while filtering private fields', async t => {
  const log = t.mock.method(console, 'log', () => {});
  const code = await main(['status', ...run, '--runId=' + runId], owner, async req => {
    assert.equal(req.runId, runId);
    return {
      exitCode: 0, version: 'v1.2', phase: 'status', elapsedMs: 12.5, bytes: 150,
      runId, generation: 2, subject: 'private', token: 'private',
      counts: {
        created: 1, expected: 2, actual: 1, token: 'private',
        byKind: { candidate: { created: 1, expected: 2, actual: 1, data: 'private' } },
      },
      conflicts: [],
    };
  });
  assert.equal(code, 0);
  assert.equal(log.mock.callCount(), 1);
  const metrics = { created: 1, updated: 0, deleted: 0, preserved: 0, expected: 2, actual: 1 };
  assert.deepEqual(JSON.parse(log.mock.calls[0].arguments[0]), {
    exitCode: 0, version: 'v1.2', phase: 'status', elapsedMs: 12.5, bytes: 150, runId, generation: 2,
    counts: { ...metrics, byKind: { candidate: metrics } }, conflicts: [],
  });
});

test('conflicts, unmet prerequisites and incomplete operations keep their exit codes without raw errors', async t => {
  const log = t.mock.method(console, 'log', () => {});
  const argv = ['verify', '--env=local'];
  for (const exitCode of [3, 4, 5]) {
    const code = await main(argv, owner, async () => ({
      exitCode, phase: 'verify', conflicts: [{ code: 'UNOWNED', key: 'demo/user/1', detail: 'private' }],
    }));
    assert.equal(code, exitCode);
    const json = log.mock.calls.at(-1).arguments[0];
    assert.doesNotMatch(json, /private/);
    const report = JSON.parse(json);
    assert.equal(report.exitCode, code);
    assert.deepEqual(report.conflicts, [{ code: 'UNOWNED', key: 'demo/user/1' }]);
  }
  assert.equal(await main(argv, owner, async () => { throw new Error('private'); }), 5);
  assert.doesNotMatch(log.mock.calls.at(-1).arguments[0], /private/);
  assert.equal(await main(argv, owner, async () => ({ exitCode: 42 })), 5);
});

test('report text and count keys cannot echo URLs, emails or nested arbitrary values', async t => {
  const log = t.mock.method(console, 'log', () => {});
  const raw = 'postgres://private@example.invalid';
  await main(['status', '--env=local'], owner, async () => ({
    exitCode: 4, phase: raw, version: raw, runId: raw, generation: raw, bytes: raw, elapsedMs: raw,
    conflicts: [{ code: raw, key: raw }, raw], counts: { created: raw, byKind: { [raw]: {} } },
  }));
  const json = log.mock.calls[0].arguments[0];
  assert.equal(JSON.parse(json).exitCode, 4);
  assert.doesNotMatch(json, /private|postgres/);
});
