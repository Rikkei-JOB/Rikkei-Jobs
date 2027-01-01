import { createHash } from 'node:crypto';
import { writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { createRemoteJWKSet, jwtVerify } from 'jose';
import { parseRequest } from './request.mjs';

const issuer = 'https://token.actions.githubusercontent.com';
const ref = 'refs/heads/main';
const workflow = '/.github/workflows/manage-sample-data.yml@' + ref;
const flags = ['env', 'scope', 'group', 'size', 'scenario', 'runId', 'requestId', 'anchor'];
const fields = new Set(['action', 'dry-run', ...flags]);

/** @import { Actor, Request } from './types.mjs' */
/** @typedef {Record<string, unknown>} Form */
/** @param {unknown} condition @returns {asserts condition} */
function check(condition) {
  if (!condition) throw new Error('DENIED');
}

/** @param {Form} input */
function argumentsFor(input) {
  check(input && typeof input === 'object' && !Array.isArray(input));
  check(Object.keys(input).every(key => fields.has(key)));
  check(typeof input.action === 'string' && ['ec2', 'demo', 'staging'].some(env => env === input.env));
  check(!('dry-run' in input) || typeof input['dry-run'] === 'boolean');
  const argv = [input.action];
  for (const name of flags) {
    if (!(name in input) || input[name] === '') continue;
    check(typeof input[name] === 'string');
    argv.push('--' + name + '=' + input[name]);
  }
  if (input['dry-run'] === false) argv.push('--apply');
  return argv;
}

/** @param {Form} input @param {Actor} identity */
export function dispatch(input, identity) {
  return parseRequest(argumentsFor(input), identity);
}

// Validate syntax before asking for a token. Only host.actors grants access.
/** @param {Form} input */
function normalize(input) {
  return dispatch(input, { subject: 'validation', environments: ['ec2', 'demo', 'staging'],
    permissions: ['read', 'manage:run', 'write:shared'] });
}

// A1 fixes the order of the main fields. argumentsFor fixes optional field order.
/** @param {Request} request @param {{revision?:string,releaseId?:string}} target */
export function audience(request, { revision, releaseId }) {
  check(typeof revision === 'string' && /^[a-f0-9]{40}$/.test(revision));
  check(typeof releaseId === 'string' && /^[1-9]\d*-[1-9]\d*$/.test(releaseId));
  const digest = createHash('sha256').update(JSON.stringify([revision, request])).digest('hex');
  return 'samples:' + request.env + ':' + releaseId + ':' + digest;
}

/** @param {NodeJS.ProcessEnv} env */
async function prove(env) {
  check(env.GITHUB_EVENT_NAME === 'workflow_dispatch' && env.GITHUB_REF === ref && env.GITHUB_RUN_ATTEMPT === '1');
  check(env.SAMPLE_INPUT && env.ACTIONS_ID_TOKEN_REQUEST_URL);
  const input = JSON.parse(env.SAMPLE_INPUT);
  const target = { revision: env.GITHUB_SHA, releaseId: env.SAMPLE_RELEASE_ID };
  const url = new URL(env.ACTIONS_ID_TOKEN_REQUEST_URL);
  check(url.protocol === 'https:' && env.ACTIONS_ID_TOKEN_REQUEST_TOKEN);
  url.searchParams.set('audience', audience(normalize(input), target));
  const response = await fetch(url, {
    headers: { Authorization: 'Bearer ' + env.ACTIONS_ID_TOKEN_REQUEST_TOKEN },
    redirect: 'error', signal: AbortSignal.timeout(10000),
  });
  check(response.ok);
  const { value: token } = await response.json();
  check(typeof token === 'string' && token.length > 0);
  return JSON.stringify({ input, token });
}

/**
 * @param {string} message
 * @param {import('./host.mjs').Config & {oidc:{repository:string,repositoryId:string,subject:string}}} host
 * @param {import('jose').JWTVerifyGetKey} keys
 * @param {typeof import('./host.mjs').launch} launch
 */
export async function receive(message, host, keys, launch) {
  const envelope = JSON.parse(message);
  check(Object.keys(envelope).length === 2);
  const { input, token } = envelope;
  const request = normalize(input);
  const { repository, repositoryId, subject } = host.oidc;
  check(host.env === request.env && typeof subject === 'string' && subject.length > 0);
  check(typeof repository === 'string' && repository && typeof repositoryId === 'string' && /^\d+$/.test(repositoryId));
  const aud = audience(request, host);
  const { payload } = await jwtVerify(token, keys, {
    algorithms: ['RS256'], issuer, audience: aud, subject, maxTokenAge: '5m',
    requiredClaims: ['exp', 'jti', 'actor', 'actor_id'],
  });
  const expected = {
    aud, repository, repository_id: repositoryId, ref, environment: host.env,
    workflow_ref: repository + workflow, workflow_sha: host.revision, sha: host.revision,
    event_name: 'workflow_dispatch', run_attempt: '1',
  };
  check(Object.entries(expected).every(([key, value]) => payload[key] === value));
  check(typeof payload.actor_id === 'string' && /^[1-9]\d*$/.test(payload.actor_id));
  check(typeof payload.actor === 'string' && payload.actor && typeof payload.jti === 'string' && payload.jti);
  const owner = 'github-' + payload.actor_id;
  const matches = host.actors.filter(actor => actor.subject === owner);
  check(matches.length === 1);
  dispatch(input, matches[0]);

  // Atomic across SSH sessions, redeploys and restarts. Store no bearer data.
  const id = createHash('sha256').update(payload.jti).digest('hex');
  await writeFile(join(host.stateDir, 'sample-proof-' + id), '', { flag: 'wx', mode: 0o600 });
  return launch(host, argumentsFor(input), owner);
}

async function readMessage() {
  const chunks = [];
  let length = 0;
  for await (const chunk of process.stdin) {
    length += chunk.length;
    check(length <= 65536);
    chunks.push(chunk);
  }
  return Buffer.concat(chunks).toString('utf8');
}

if (import.meta.main) {
  try {
    if (process.argv[2] === 'prove') {
      check(!process.stdout.isTTY);
      process.stdout.write(await prove(process.env));
    } else {
      check(process.argv[2] === 'receive');
      const { launch, loadHost } = await import('./host.mjs');
      const keys = createRemoteJWKSet(new URL(issuer + '/.well-known/jwks'));
      process.exitCode = await receive(await readMessage(), await loadHost(), keys, launch);
    }
  } catch {
    if (process.argv[2] === 'receive') console.log('{"phase":"request","exitCode":2,"conflicts":[{"code":"DENIED"}]}');
    process.exitCode = 2;
  }
}
