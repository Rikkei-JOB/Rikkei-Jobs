import { readFile } from 'node:fs/promises';

/** @import { Entry, Environment, Size } from '../types.mjs' */
/**
 * @typedef {{query: (sql: string, values?: unknown[]) =>
 *   Promise<{rows: any[], rowCount: number | null}>}} SqlClient
 * @typedef {{env: Environment, scopeId: string, generation: number}} Scope
 * @typedef {Scope & {version: string, seed: string, anchor: string, size: Size,
 *   state: string, errorCode?: string}} Dataset
 * @typedef {Entry & Scope & {file?: string}} OwnedEntry
 */

/**
 * Only called by the locked apply path after preflight.
 * @param {SqlClient} client
 */
export async function installRegistry(client) {
  for (const name of ['001-registry.sql', '002-sample-views.sql', '003-runs.sql', '004-run-lifecycle.sql']) {
    const ddl = await readFile(new URL(`../../sql/${name}`, import.meta.url), 'utf8');
    await client.query(ddl);
  }
}

/** @param {SqlClient} client */
export async function registryInstalled(client) {
  const { rows } = await client.query("SELECT to_regnamespace('sample_data') IS NOT NULL AS present");
  return rows[0].present;
}

/** @param {Scope} scope */
function scopeValues({ env, scopeId, generation }) {
  return [env, scopeId, generation];
}

/** @param {unknown} code */
export function safeErrorCode(code) {
  if (code == null) return null;
  return typeof code === 'string' && /^[A-Z][A-Z0-9_]{0,63}$/.test(code) ? code : 'UNKNOWN';
}

/** @param {SqlClient} client @param {Dataset} dataset */
export async function saveDataset(client, dataset) {
  await client.query(`
    INSERT INTO sample_data.datasets
      (env, scope_id, generation, version, seed, anchor, size, state, error_code)
    VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9)
    ON CONFLICT (env, scope_id, generation) DO UPDATE SET
      version = excluded.version, seed = excluded.seed, anchor = excluded.anchor,
      size = excluded.size, state = excluded.state, error_code = excluded.error_code`,
  [...scopeValues(dataset), dataset.version, dataset.seed, dataset.anchor,
    dataset.size, dataset.state, safeErrorCode(dataset.errorCode)]);
}

/** @param {SqlClient} client @param {Scope} scope @returns {Promise<Dataset | null>} */
export async function readDataset(client, scope) {
  if (!await registryInstalled(client)) return null;
  // pg decodes a date as a local Date by default. Keep the civil date intact.
  const { rows } = await client.query(`
    SELECT env, scope_id AS "scopeId", generation, version, seed,
           to_char(anchor, 'YYYY-MM-DD') AS anchor, size, state, error_code AS "errorCode"
      FROM sample_data.datasets WHERE env=$1 AND scope_id=$2 AND generation=$3`,
  scopeValues(scope));
  const dataset = rows[0];
  if (!dataset) return null;
  if (dataset.errorCode === null) delete dataset.errorCode;
  return dataset;
}

/** @param {SqlClient} client @param {Scope} scope @returns {Promise<OwnedEntry[]>} */
export async function listEntries(client, scope) {
  if (!await registryInstalled(client)) return [];
  // Before the first seed commits, the planner has no cardinality statistics.
  // Read both sets in one snapshot, without a nested scan of all edges per key.
  const { rows } = await client.query(`
    SELECT * FROM (
      SELECT env, scope_id AS "scopeId", generation, key, kind, group_name AS "group",
             real_id AS "realId", fingerprint, version, file, NULL::text[] AS "dependsOn"
        FROM sample_data.entries WHERE env=$1 AND scope_id=$2 AND generation=$3
      UNION ALL
      SELECT NULL, NULL, NULL, key, NULL, NULL, NULL, NULL, NULL, NULL, array_agg(depends_on ORDER BY ordinal)
        FROM sample_data.edges WHERE env=$1 AND scope_id=$2 AND generation=$3 GROUP BY key
    ) scoped ORDER BY key COLLATE "C", kind NULLS LAST`, scopeValues(scope));
  const entries = [];
  for (const row of rows) {
    if (row.kind === null) {
      const owner = entries.at(-1);
      if (owner?.key !== row.key) throw new Error('MISSING_OWNER');
      owner.dependsOn = row.dependsOn;
      continue;
    }
    if (row.file === null) delete row.file;
    // Never copy business rows or credentials into the ownership ledger.
    entries.push({ ...row, data: {}, dependsOn: [] });
  }
  return entries;
}

/**
 * Use the business transaction's client for all statements, including edges.
 * A collision is never an implicit transfer of ownership.
 * @param {SqlClient} client
 * @param {OwnedEntry} entry
 * @param {OwnedEntry} [previous] The version observed by the planner on update.
 */
export async function record(client, entry, previous) {
  const key = [...scopeValues(entry), entry.key];
  const params = [...key, entry.kind, entry.group, entry.realId, entry.fingerprint,
    entry.version, entry.file ?? null];
  if (previous) {
    const identity = /** @type {const} */ (['env', 'scopeId', 'generation', 'key', 'kind', 'group', 'realId']);
    if (identity.some(field => entry[field] !== previous[field])) throw new Error('STALE_ENTRY');
    const { rowCount } = await client.query(`
      UPDATE sample_data.entries SET fingerprint=$8, version=$9, file=$10
       WHERE env=$1 AND scope_id=$2 AND generation=$3 AND key=$4
         AND kind=$5 AND group_name=$6 AND real_id=$7 AND version=$11 AND fingerprint=$12`,
    [...params, previous.version, previous.fingerprint]);
    if (!rowCount) throw new Error('STALE_ENTRY');
    await client.query(`DELETE FROM sample_data.edges
      WHERE env=$1 AND scope_id=$2 AND generation=$3 AND key=$4`, key);
  } else {
    await client.query(`INSERT INTO sample_data.entries
      (env, scope_id, generation, key, kind, group_name, real_id, fingerprint, version, file)
      VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10)`, params);
  }
  if (entry.dependsOn.length) {
    await client.query(`INSERT INTO sample_data.edges
      (env, scope_id, generation, key, depends_on, ordinal)
      SELECT $1,$2,$3,$4,dependency,position
        FROM unnest($5::text[]) WITH ORDINALITY AS links(dependency,position)`,
    [...key, entry.dependsOn]);
  }
}

/** @param {SqlClient} client @param {OwnedEntry} entry */
export async function forget(client, entry) {
  const { rowCount } = await client.query(`DELETE FROM sample_data.entries
    WHERE env=$1 AND scope_id=$2 AND generation=$3 AND key=$4 AND kind=$5
      AND real_id=$6 AND version=$7 AND fingerprint=$8`,
  [...scopeValues(entry), entry.key, entry.kind, entry.realId, entry.version, entry.fingerprint]);
  if (!rowCount) throw new Error('STALE_ENTRY');
}

/** @typedef {{attemptId: string, inputDigest: string, backup?: import('../engine/backup.mjs').Backup}} Attempt */

/** @param {SqlClient} client @param {Scope} scope @returns {Promise<Attempt | null>} */
export async function activeAttempt(client, scope) {
  if (!(await client.query("SELECT to_regclass('sample_data.attempts') AS name")).rows[0].name) return null;
  const { rows } = await client.query(`
    SELECT attempt_id AS "attemptId", input_digest AS "inputDigest", backup
      FROM sample_data.attempts WHERE env=$1 AND scope_id=$2 AND generation=$3 AND NOT finished`,
  scopeValues(scope));
  return rows[0] ?? null;
}

/** Use the same transaction as saveDataset so even a SQL-only interruption has a resume key.
 * @param {SqlClient} client @param {Scope} scope @param {Attempt} attempt */
export async function startAttempt(client, scope, { attemptId, inputDigest, backup }) {
  await client.query(`
    INSERT INTO sample_data.attempts (env,scope_id,generation,attempt_id,input_digest,backup)
    VALUES ($1,$2,$3,$4,$5,$6)`, [...scopeValues(scope), attemptId, inputDigest, backup ?? null]);
}

/** @param {SqlClient} client @param {Scope} scope @param {string} attemptId */
export async function finishAttempt(client, scope, attemptId) {
  const { rowCount } = await client.query(`
    UPDATE sample_data.attempts SET finished=true
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND attempt_id=$4 AND NOT finished`,
  [...scopeValues(scope), attemptId]);
  if (!rowCount) throw new Error('STALE_ATTEMPT');
}

/** @param {SqlClient} client @param {Scope} scope @param {string} attemptId */
export async function confirmedKeys(client, scope, attemptId) {
  const { rows } = await client.query(`
    SELECT operation_key FROM sample_data.operations
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND receipt->>'attemptId'=$4 AND state='DONE'`,
  [...scopeValues(scope), attemptId]);
  return new Set(rows.map(row => row.operation_key));
}
