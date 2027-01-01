import { parseArgs } from 'node:util';

/** @import { Actor, Request } from './types.mjs' */

const actions = /** @type {const} */ (['status', 'verify', 'seed', 'update', 'reset', 'clean']);
const environments = /** @type {const} */ (['local', 'ec2', 'demo', 'staging']);
const options = /** @type {const} */ ({
  env: { type: 'string' },
  group: { type: 'string' },
  size: { type: 'string' },
  scope: { type: 'string' },
  scenario: { type: 'string' },
  requestId: { type: 'string' },
  runId: { type: 'string' },
  anchor: { type: 'string' },
  apply: { type: 'boolean' },
});

export const runIdPattern = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i;
const identifier = /^[a-z0-9][a-z0-9_-]*$/i;

/**
 * @param {unknown} condition
 * @param {string} code
 * @returns {asserts condition}
 */
function check(condition, code) {
  if (!condition) throw new Error(code);
}

/**
 * @template {string} T
 * @param {string | undefined} value
 * @param {readonly T[]} choices
 * @param {string} code
 */
function oneOf(value, choices, code) {
  const selected = choices.find(choice => choice === value);
  check(selected, code);
  return selected;
}

/** @param {string[]} args */
function readFlags(args) {
  let parsed;
  try {
    parsed = parseArgs({ args, options, strict: true, tokens: true });
  } catch {
    // Node's parser messages may include raw option values.
    throw new Error('INVALID_ARGUMENTS');
  }
  const names = parsed.tokens.filter(token => token.kind === 'option').map(token => token.name);
  check(new Set(names).size === names.length, 'DUPLICATE_OPTION');
  return parsed.values;
}

/**
 * @param {Request['action']} action
 * @param {Request['scope']} scope
 * @param {Pick<Request, 'scenario' | 'requestId' | 'runId' | 'anchor'>} details
 */
function validateScope(action, scope, { scenario, requestId, runId, anchor }) {
  if (scope === 'run' && action === 'seed') {
    check(scenario && identifier.test(scenario), 'SCENARIO_REQUIRED');
    check(requestId && identifier.test(requestId), 'REQUEST_ID_REQUIRED');
    check(runId === undefined, 'UNEXPECTED_RUN_ID');
  } else {
    check(scenario === undefined && requestId === undefined, 'UNEXPECTED_SCENARIO_OPTIONS');
    if (scope === 'run') {
      check(runId, 'RUN_ID_REQUIRED');
      check(runIdPattern.test(runId), 'INVALID_RUN_ID');
    } else {
      check(runId === undefined, 'UNEXPECTED_RUN_ID');
    }
  }
  if (anchor !== undefined) {
    check(scope === 'shared' && ['seed', 'reset'].includes(action), 'UNEXPECTED_ANCHOR');
    const date = new Date(anchor);
    check(/^\d{4}-\d{2}-\d{2}$/.test(anchor) && date.getUTCFullYear() > 0
      && date.toISOString().slice(0, 10) === anchor, 'INVALID_ANCHOR');
  }
}

/**
 * @param {string[]} argv
 * @param {Actor} actor Trusted launcher identity.
 * @returns {Request}
 */
export function parseRequest(argv, actor) {
  const [command, ...args] = argv;
  const action = oneOf(command, actions, 'INVALID_ACTION');
  const {
    env: target, scope: area = 'shared', group: selection = 'all', size: scale,
    apply = false, ...details
  } = readFlags(args);
  const env = oneOf(target, environments, 'INVALID_ENV');
  const scope = oneOf(area, ['shared', 'run'], 'INVALID_SCOPE');
  const group = oneOf(selection, ['demo', 'testing', 'bulk', 'all'], 'INVALID_GROUP');
  const size = oneOf(scale ?? (env === 'local' ? 'compact' : 'full'), ['compact', 'full'], 'INVALID_SIZE');
  validateScope(action, scope, details);

  const readOnly = action === 'status' || action === 'verify';
  const permission = readOnly ? 'read' : scope === 'run' ? 'manage:run' : 'write:shared';
  check(typeof actor?.subject === 'string' && actor.subject.trim()
    && Array.isArray(actor.environments) && actor.environments.includes(env)
    && Array.isArray(actor.permissions) && actor.permissions.includes(permission), 'DENIED');
  check(!readOnly || !apply, 'READ_ONLY_ACTION');

  return { action, env, scope, group, size, dryRun: !apply, ...details };
}
