/** @import { Actor, Environment, Request } from '../types.mjs' */
/**
 * Only the trusted launcher may supply the cross-owner grant. Every tester
 * already needs manage:run to create or change their own copies.
 * @typedef {Actor & {manageAllRuns?: boolean}} RunActor
 * @typedef {Request['action'] | 'open'} RunAction
 */

/** @param {RunActor} actor @param {{env: Environment, owner: string, state: string}} run
 * @param {RunAction} action */
export function authorize(actor, run, action) {
  const read = ['status', 'verify', 'open'].includes(action);
  if ((!read && !['seed', 'reset', 'clean', 'update'].includes(action))
      || typeof actor?.subject !== 'string' || !actor.subject.trim()
      || !Array.isArray(actor.environments) || !actor.environments.includes(run.env)
      || !Array.isArray(actor.permissions) || !actor.permissions.includes(read ? 'read' : 'manage:run')
      || (actor.subject !== run.owner && actor.manageAllRuns !== true)) {
    throw new Error('DENIED');
  }
  if (action === 'open' && run.state !== 'READY') throw new Error('NOT_READY');
}
