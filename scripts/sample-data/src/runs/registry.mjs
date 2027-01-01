import { createHash, randomUUID } from 'node:crypto';
import { scenario } from '../scenarios.mjs';
import { authorize } from './auth.mjs';

/** @import { Environment, Manifest, Request } from '../types.mjs' */
/** @import { RunAction, RunActor } from './auth.mjs' */
/** @import { SqlClient } from '../store/registry.mjs' */
/**
 * @typedef {{images: Record<string, string>, revision?: string}} Release
 * @typedef {{kind: string, name: string}} Resource
 * @typedef {{env: Environment, runId: string, generation: number, owner: string, scenario: string,
 *   requestId: string, version: string, anchor: string, digest: string, release: Release,
 *   snapshot: Manifest, references: string[], resources: Resource[], state: string, lifecycle?: any, origin?: string}} Run
 */

const columns = `env, run_id AS "runId", generation, owner, scenario, request_id AS "requestId",
  version, to_char(anchor,'YYYY-MM-DD') AS anchor, digest, release, snapshot,
  catalog_refs AS "references", resources, state, lifecycle, origin`;
const transitions = new Map([
  ['RESERVED', ['BUILDING', 'RECOVERY_REQUIRED']],
  ['BUILDING', ['READY', 'RECOVERY_REQUIRED']],
  ['READY', ['RECOVERY_REQUIRED']],
]);

// Only the unexpanded business manifest belongs here. Never retain adapter
// settings, credentials, files or arbitrary nested fields from a caller.
const fields = new Set(['id', 'companyId', 'branchId', 'jobId', 'email', 'role', 'fullName',
  'lmsCode', 'status', 'position', 'project', 'skills', 'level', 'targetPosition', 'salaryMin',
  'salaryMax', 'jd', 'isPublic', 'incomplete', 'readOnlyRefs', 'date']);

/** @param {string} id @param {Manifest} manifest @returns {Manifest} */
export function snapshotFor(id, manifest) {
  const { version, seed, anchor, size, items } = scenario(id, manifest);
  return { version, seed, anchor, size, items: items.map(({ key, kind, group, dependsOn, data }) => ({
    key, kind, group, dependsOn,
    data: Object.fromEntries(Object.entries(data).filter(([field, value]) => fields.has(field)
      && (value === null || ['string', 'boolean', 'number'].includes(typeof value)
        || (Array.isArray(value) && value.every(v => typeof v === 'string'))))),
  })) };
}

/** Bind to the trusted host registry and deployment image inventory.
 * @param {SqlClient} client @param {Release} release */
export function runRegistry(client, release) {
  const images = Object.entries(release?.images ?? {});
  if (!images.length || images.some(([name, image]) => !/^[a-z0-9_-]+$/.test(name)
      || typeof image !== 'string' || !/^[a-z0-9][a-z0-9./_:-]*@sha256:[a-f0-9]{64}$/.test(image))) {
    throw new Error('INVALID_RELEASE');
  }
  const { revision } = release;
  if (revision !== undefined && !/^[a-f0-9]{40}$/.test(revision)) throw new Error('INVALID_RELEASE');
  const pinned = JSON.stringify({ images: Object.fromEntries(images), revision });

  /** @param {RunActor} actor @param {Environment} env @param {string} runId
   * @param {RunAction} action @returns {Promise<Run>} */
  async function get(actor, env, runId, action) {
    const { rows } = await client.query(`SELECT ${columns} FROM sample_data.runs
      WHERE env=$1 AND run_id=$2`, [env, runId]);
    if (!rows.length) throw new Error('DENIED');
    authorize(actor, rows[0], action);
    if (action === 'open' && rows[0].lifecycle?.phase === 'withdraw') throw new Error('NOT_READY');
    return rows[0];
  }

  /** @param {RunActor} actor @param {Request} req @param {Manifest} manifest @returns {Promise<Run>} */
  async function reserve(actor, req, manifest) {
    const { env, requestId, scenario: id, size, group } = req;
    if (req.scope !== 'run' || req.action !== 'seed' || req.dryRun !== false
        || !requestId || !id || req.runId !== undefined || req.anchor !== undefined) throw new Error('DENIED');
    authorize(actor, { env, owner: actor?.subject, state: 'RESERVED' }, 'seed');
    const key = [env, actor.subject, requestId];
    // Only caller-controlled parameters define a retry. The release, clock
    // and generator version may have changed since the first successful insert.
    const digest = createHash('sha256').update(JSON.stringify([env, requestId, id, size, group])).digest('hex');
    async function find() {
      const { rows } = await client.query(`SELECT ${columns} FROM sample_data.runs
        WHERE env=$1 AND owner=$2 AND request_id=$3`, key);
      if (rows.length && rows[0].digest !== digest) throw new Error('REQUEST_CONFLICT');
      return rows[0];
    }
    const previous = await find();
    if (previous) return previous;
    if (manifest.size !== size) throw new Error('INVALID_SIZE');
    const snapshot = snapshotFor(id, manifest);
    const refs = snapshot.items.flatMap(i => Array.isArray(i.data.readOnlyRefs) ? i.data.readOnlyRefs : []);
    const { rows } = await client.query(`INSERT INTO sample_data.runs
      (env, owner, request_id, run_id, generation, scenario, version, anchor,
       digest, release, snapshot, catalog_refs, state)
      VALUES ($1,$2,$3,$4,1,$5,$6,$7,$8,$9,$10,$11,'RESERVED')
      ON CONFLICT (env, owner, request_id) DO NOTHING RETURNING ${columns}`,
    [...key, randomUUID(), id, snapshot.version, snapshot.anchor, digest, pinned,
      JSON.stringify(snapshot), JSON.stringify([...new Set(refs)].sort())]);
    // A separate READ COMMITTED statement sees a concurrent winner even if
    // it was still uncommitted when our INSERT began.
    const run = rows[0] ?? await find();
    if (!run) throw new Error('STALE_RUN');
    return run;
  }

  /** Internal writes require an authorized Run under the host's run lock.
   * @param {Run} run @param {string} expected @param {string} next
   * @param {Resource[]} additions @returns {Promise<Run>} */
  async function update(run, expected, next, additions) {
    const { rows } = await client.query(`UPDATE sample_data.runs SET state=$5,
      resources=resources || COALESCE((SELECT jsonb_agg(resource ORDER BY ordinal)
        FROM jsonb_array_elements($6::jsonb) WITH ORDINALITY AS supplied(resource, ordinal)
        WHERE NOT resources @> jsonb_build_array(resource)), '[]'::jsonb)
      WHERE env=$1 AND run_id=$2 AND generation=$3 AND state=$4 AND owner=$7
      RETURNING ${columns}`,
    [run.env, run.runId, run.generation, expected, next, JSON.stringify(additions), run.owner]);
    if (!rows.length) throw new Error('STALE_RUN');
    return rows[0];
  }

  /** @param {Run} run @param {string} expected @param {string} next */
  async function transition(run, expected, next) {
    if (!transitions.get(expected)?.includes(next)) throw new Error('INVALID_TRANSITION');
    return update(run, expected, next, []);
  }

  /** @param {Run} run @param {Resource[]} resources */
  async function recordResources(run, resources) {
    const inventory = new Map();
    for (const { kind, name } of resources) {
      if (typeof kind !== 'string' || !kind || typeof name !== 'string' || !name) throw new Error('INVALID_RESOURCE');
      inventory.set(JSON.stringify([kind, name]), { kind, name });
    }
    return update(run, 'BUILDING', 'BUILDING', [...inventory.values()]);
  }

  return { reserve, get, transition, recordResources };
}
