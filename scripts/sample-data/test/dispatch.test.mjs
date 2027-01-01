import assert from 'node:assert/strict';
import test from 'node:test';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { generateKeyPair, SignJWT } from 'jose';
import { audience, dispatch, receive } from '../src/dispatch.mjs';
import { parseRequest } from '../src/request.mjs';
import { observeRows, plan } from '../src/engine/plan.mjs';

const { privateKey, publicKey } = await generateKeyPair('RS256');
const actor = { subject: 'github-123', environments: ['ec2'], permissions: ['write:shared', 'manage:run'] };
const input = { action: 'seed', env: 'ec2', scope: 'shared', size: 'compact', group: 'all',
  'dry-run': true, scenario: '', runId: '', requestId: '', anchor: '' };
const host = { env: 'ec2', revision: 'a'.repeat(40), releaseId: '72-1', actors: [actor],
  oidc: { repository: 'org/jobs', repositoryId: '42', subject: 'repo:org/jobs:environment:ec2' } };
const claims = {
  iss: 'https://token.actions.githubusercontent.com', sub: host.oidc.subject,
  actor: 'tester', actor_id: '123', environment: 'ec2', repository: 'org/jobs', repository_id: '42',
  ref: 'refs/heads/main', event_name: 'workflow_dispatch', run_attempt: '1',
  workflow_ref: 'org/jobs/.github/workflows/manage-sample-data.yml@refs/heads/main',
  workflow_sha: host.revision, sha: host.revision,
};
async function envelope(form = input, overrides = {}) {
  const token = await new SignJWT({ ...claims, aud: audience(dispatch(form, actor), host), ...overrides })
    .setIssuedAt().setExpirationTime(overrides.exp ?? '5m').setJti(crypto.randomUUID())
    .setProtectedHeader({ alg: 'RS256' }).sign(privateKey);
  return { input: form, token };
}

async function fixture(t) {
  const stateDir = await mkdtemp(join(tmpdir(), 'samples-'));
  t.after(() => rm(stateDir, { recursive: true, force: true }));
  return { ...host, stateDir };
}

test('CLI and Actions produce identical plans with preview by default', () => {
  function preview(request) {
    const item = { key: 'demo/account/1', group: 'demo', kind: 'account', dependsOn: [], data: {} };
    return { plan: plan(request, { items: [item], version: 'test', size: 'compact' }, [],
      new Map([[item.key, observeRows(item, undefined, [], [])]])) };
  }
  const cli = preview(parseRequest(['seed', '--env=ec2', '--size=compact'], actor));
  const actions = preview(dispatch({ action: 'seed', env: 'ec2', size: 'compact' }, actor));
  assert.equal(cli.plan.orderedOps[0].action, 'create');
  assert.deepEqual(cli.plan, actions.plan);
  assert.equal(dispatch(input, actor).dryRun, true);
  assert.equal(dispatch({ ...input, 'dry-run': false }, actor).dryRun, false);
});

test('rejectSpoof before host operations', async t => {
  const config = await fixture(t);
  let remoteCalls = 0;
  const call = (payload, target = config) => receive(JSON.stringify(payload), target, publicKey,
    async () => { remoteCalls++; return 0; });
  const valid = await envelope();
  for (const change of [{ ref: 'refs/heads/test' }, { repository: 'fork/jobs' }, { repository_id: '77' },
    { sub: 'other' }, { actor_id: '124' }, { run_attempt: '2' }, { run_attempt: null },
    { event_name: 'push' }, { event_name: 'pull_request' }, { environment: 'demo' },
    { workflow_ref: 'other' }, { workflow_sha: 'b'.repeat(40) }, { sha: 'HEAD' },
    { iss: 'https://example.invalid' }, { aud: 'wrong' }, { exp: 1 }]) {
    await assert.rejects(call(await envelope(input, change)));
  }
  for (const change of [{ actor: 'tester' }, { env: 'local' }, { env: 'preview' }, { env: 'staging' },
    { action: 'reset', scope: 'run' }, { group: 'bulk' }, { 'dry-run': 'false' }, { 'dry-run': false },
    { release: 'latest' }, { anchor: ['2001-01-01'] }]) {
    await assert.rejects(call({ ...valid, input: { ...input, ...change } }));
  }
  for (const change of [{ revision: '' }, { releaseId: 'latest' }, { releaseId: '72-2' },
    { actors: [{ ...actor, permissions: [] }] }]) {
    await assert.rejects(call(valid, { ...config, ...change }));
  }
  await assert.rejects(call({ ...valid, subject: actor.subject }));
  await assert.rejects(call({ ...valid, token: valid.token + 'invalid' }));
  await assert.rejects(receive('{', config, publicKey, async () => { remoteCalls++; }));
  assert.equal(remoteCalls, 0);
});

test('only one use per proof, a fresh dispatch can reuse the same requestId', async t => {
  const config = await fixture(t);
  const form = { ...input, scope: 'run', scenario: 'jobs', requestId: 'test-1', 'dry-run': false };
  const requests = [];
  const call = message => receive(JSON.stringify(message), config, publicKey,
    async (target, argv, subject) => {
      assert.equal(target, config);
      assert.equal(subject, actor.subject);
      requests.push(parseRequest(argv, actor));
      return 3;
    });
  const first = await envelope(form);
  const results = await Promise.allSettled([call(first), call(first)]);
  assert.deepEqual(results.map(r => r.status).sort(), ['fulfilled', 'rejected']);
  await assert.rejects(call(first));
  assert.equal(await call(await envelope(form)), 3);
  assert.deepEqual(requests, [dispatch(form, actor), dispatch(form, actor)]);
});
