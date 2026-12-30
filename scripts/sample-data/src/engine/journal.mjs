import { createHash } from 'node:crypto';
import fs from 'node:fs/promises';
import { join } from 'node:path';
import { runIdPattern } from '../request.mjs';
import { forget, readDataset, record } from '../store/registry.mjs';
import { fingerprint } from './plan.mjs';

/** @import { Adapter, Context, Operation, Receipt, Observed } from '../types.mjs' */
/** @import { OwnedEntry, Scope, SqlClient } from '../store/registry.mjs' */
/**
 * @typedef {Context & Scope & {version: string, attemptId: string,
 *   client: SqlClient & {getTransactionStatus: () => string}, files: {root?: string}}} ApplyContext
 * @typedef {ApplyContext & {operationKey: string}} ExternalContext
 * @typedef {Adapter & {external?: boolean, fileOnly?: boolean}} Writer
 * @typedef {Observed & {absent?: boolean, proof?: Receipt & {operationKey: string, [publication]?: string}, file?: string}} Evidence
 * @typedef {Receipt & {file: string}} FileReceipt
 */

const publication = Symbol('file publication');
const removal = Symbol('file removal');

/** @param {Scope} ctx */
const scope = ctx => [ctx.env, ctx.scopeId, ctx.generation];

/** The executor creates a fresh UUID per command and reuses it only for recovery.
 * @param {ApplyContext} ctx @param {Operation} op */
export function operationKey(ctx, op) {
  if (!runIdPattern.test(ctx.attemptId)) throw new Error('INVALID_ATTEMPT');
  return fingerprint({
    scope: scope(ctx), version: ctx.version, attempt: ctx.attemptId,
    action: op.action, key: op.item.key,
  });
}

/** @param {ApplyContext} ctx @param {Operation} op @param {boolean} external */
function metadata(ctx, op, external) {
  const base = { attemptId: ctx.attemptId, kind: op.item.kind, digest: fingerprint({ op, external }) };
  if (external && op.action === 'update' && op.entry) {
    return { ...base, previous: { version: op.entry.version, fingerprint: op.entry.fingerprint,
      dependsOn: op.entry.dependsOn, file: /** @type {OwnedEntry} */ (op.entry).file } };
  }
  if (op.action !== 'delete' || !op.entry) return base;
  if (!external) return { ...base, external };
  // An external receipt can commit before the domain verifies deletion.
  // Keep only registry metadata needed for another lookup, never item.data.
  const { group, version, dependsOn, file } = /** @type {OwnedEntry} */ (op.entry);
  return { ...base, external, previous: { group, version, dependsOn, file } };
}

/** Rebuild the original inspection even if forget() removed the entry and
 * the current manifest no longer mentions it. Missing evidence blocks retries.
 * @param {ApplyContext} ctx @returns {Promise<Operation[]>} */
export async function externalDeletes(ctx) {
  const { rows } = await ctx.client.query(`
    SELECT operation_key, version, key, receipt FROM sample_data.operations
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND receipt->>'attemptId'=$4
       AND action='delete' AND state IN ('DONE','CLEANUP') AND receipt->>'external' IS DISTINCT FROM 'false'`,
  [...scope(ctx), ctx.attemptId]);
  return rows.map(({ operation_key, version, key, receipt }) => {
    const { kind, realId, fingerprint, previous } = receipt;
    if (version !== ctx.version || !previous || receipt.external !== true) throw new Error('MISSING_DELETE_EVIDENCE');
    /** @type {OwnedEntry} */
    const entry = {
      env: ctx.env, scopeId: ctx.scopeId, generation: ctx.generation, key, kind, realId, fingerprint,
      version: previous.version, group: previous.group, dependsOn: previous.dependsOn, data: {},
    };
    if (previous.file !== undefined) entry.file = previous.file;
    /** @type {Operation} */
    const op = { action: 'delete', item: entry, entry };
    if (operationKey(ctx, op) !== operation_key || metadata(ctx, op, true).digest !== receipt.digest) {
      throw new Error('MISMATCHED_DELETE_EVIDENCE');
    }
    return op;
  });
}

/** @param {Scope & {client: SqlClient}} ctx */
export async function pendingOperations(ctx) {
  if (!await readDataset(ctx.client, ctx)) return [];
  const { rows } = await ctx.client.query(`
    SELECT operation_key AS "operationKey", receipt->>'attemptId' AS "attemptId",
           receipt->>'kind' AS kind, receipt->'previous' AS previous, key, action, version, state
      FROM sample_data.operations
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND state <> 'DONE'
     ORDER BY operation_key`, scope(ctx));
  return rows;
}

/** Check the whole attempt before dispatching anything, even earlier SQL batches.
 * @param {ApplyContext} ctx @param {Operation[]} ops @param {Map<string, Writer>} adapters */
export async function history(ctx, ops, adapters) {
  const dataset = await readDataset(ctx.client, ctx);
  if (!dataset || dataset.version !== ctx.version) throw new Error('VERSION_MISMATCH');
  const expected = new Map(ops.map(op => [operationKey(ctx, op), op]));
  if (expected.size !== ops.length) throw new Error('DUPLICATE_OPERATION');
  const { rows } = await ctx.client.query(`
    SELECT operation_key, version, receipt, state, action, key FROM sample_data.operations
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND
       (state <> 'DONE' OR receipt->>'attemptId'=$4)`, [...scope(ctx), ctx.attemptId]);
  // A rebuilt reset sees already recreated entries as new deletion targets.
  // Only the original attempt's committed creates supersede these deletes.
  const created = new Set(rows.filter(row => row.receipt?.attemptId === ctx.attemptId
    && row.action === 'create' && ['DONE', 'CLEANUP'].includes(row.state)).map(row => row.key));
  const previous = new Map();
  for (const row of rows) {
    const op = expected.get(row.operation_key);
    if (ctx.version !== row.version) throw new Error('VERSION_MISMATCH');
    if (row.state === 'DONE' && (!op || (op.action === 'delete' && created.has(op.item.key)))) continue;
    if (!op || row.receipt?.attemptId !== ctx.attemptId
      || row.receipt.digest !== metadata(ctx, op, adapters.get(op.item.kind)?.external === true).digest) {
      throw new Error('ATTEMPT_MISMATCH');
    }
    previous.set(op, row);
  }
  return { previous, created };
}

/** A7 can hold its table locks across multiple SQL batches. Never commit the
 * caller's transaction. External intents instead require a dedicated idle client.
 * @param {ApplyContext} ctx @param {() => Promise<void>} run */
export async function transaction({ client }, run) {
  const outer = client.getTransactionStatus() === 'T';
  await client.query(outer ? 'SAVEPOINT sample_batch' : 'BEGIN');
  try {
    await run();
    await client.query(outer ? 'RELEASE SAVEPOINT sample_batch' : 'COMMIT');
  } catch (error) {
    await client.query(outer ? 'ROLLBACK TO SAVEPOINT sample_batch' : 'ROLLBACK');
    throw error;
  }
}

/** @param {ApplyContext} ctx @param {Operation} op @param {boolean} external */
export async function intent(ctx, op, external) {
  if (external && ctx.client.getTransactionStatus() !== 'I') throw new Error('UNDURABLE_INTENT');
  await ctx.client.query(`
    INSERT INTO sample_data.operations
      (env,scope_id,generation,operation_key,version,action,key,state,receipt)
    VALUES ($1,$2,$3,$4,$5,$6,$7,'PENDING',$8)`,
  [...scope(ctx), operationKey(ctx, op), ctx.version, op.action, op.item.key, metadata(ctx, op, external)]);
}

/** Always use the business transaction for both ownership and confirmation.
 * @param {ApplyContext} ctx @param {Operation} op @param {Receipt} result */
export async function confirm(ctx, op, result) {
  const { realId, fingerprint, file } = result;
  const previous = /** @type {OwnedEntry | undefined} */ (op.entry);
  const expectedId = previous?.realId ?? op.item.data.id ?? op.item.data.realId;
  if (!realId || typeof realId !== 'string' || !fingerprint || typeof fingerprint !== 'string'
    || (expectedId != null && String(expectedId) !== realId)
    || (file != null && typeof file !== 'string')) throw new Error('BAD_RECEIPT');
  const { env, scopeId, generation, version } = ctx;
  if (op.action === 'delete') {
    if (!previous || previous.fingerprint !== fingerprint) throw new Error('STALE_ENTRY');
    await forget(ctx.client, previous);
  } else {
    await record(ctx.client, {
      ...op.item, env, scopeId, generation, version, realId, fingerprint, file,
    }, previous);
  }
  const { rowCount } = await ctx.client.query(`
    UPDATE sample_data.operations SET state=$6, error_code=NULL, receipt=receipt || $5::jsonb
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND operation_key=$4
       AND state IN ('PENDING','RECOVERY_REQUIRED')`,
  [...scope(ctx), operationKey(ctx, op), {
    realId, fingerprint, file, fileIdentity: publication in result ? result[publication] : undefined,
    removed: removal in result || undefined,
  }, publication in result ? 'CLEANUP' : 'DONE']);
  if (!rowCount) throw new Error('NO_INTENT');
}

/** @param {Record<string,unknown> | null} row */
const id = row => row?.id ?? row?.realId;

/** Evidence comes from the backend's lookup by business key and recorded
 * operation, never by echoing the request key. Absence must be authoritative.
 * @param {ExternalContext} ctx @param {Operation} op @param {Evidence} seen */
function outcome(ctx, op, seen) {
  const { byId, byNaturalKey, proof, fingerprint, references } = seen;
  if (!Array.isArray(references) || references.length) return;
  const missing = byId === null && byNaturalKey === null && fingerprint === null && !seen.file;
  /** @param {Receipt} receipt */
  const matches = receipt => id(byId) != null && id(byNaturalKey) != null
    && String(id(byId)) === receipt.realId && String(id(byNaturalKey)) === receipt.realId
    && fingerprint === receipt.fingerprint && seen.file === receipt.file;
  if (seen.absent === true && !proof) {
    if (op.action === 'create' ? missing : op.entry && matches(op.entry)) return 'absent';
  } else if (proof && !seen.absent && proof.operationKey === ctx.operationKey) {
    if (op.action === 'delete' ? missing && op.entry?.realId === proof.realId
      && op.entry.fingerprint === proof.fingerprint : matches(proof)) return proof;
  }
}

/** Rebuild the original op from the pinned manifest and current registry,
 * using pendingOperations before a new diff would see an unowned remote row.
 * @param {ApplyContext & {adapter: Writer}} ctx @param {Operation} op
 * @returns {Promise<'done'|'absent'|'ambiguous'>} */
export async function reconcile(ctx, op) {
  const { client, adapter } = ctx;
  const key = operationKey(ctx, op);
  const scoped = { ...ctx, operationKey: key };
  if (!adapter.external || client.getTransactionStatus() !== 'I') return 'ambiguous';
  const dataset = await readDataset(client, ctx);
  const { rows: [saved] } = await client.query(`
    SELECT state, version, receipt FROM sample_data.operations
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND operation_key=$4`, [...scope(ctx), key]);
  if (!saved || dataset?.version !== ctx.version || saved.version !== ctx.version
    || saved.receipt?.digest !== metadata(ctx, op, true).digest) return 'ambiguous';
  if (saved.state === 'DONE') return 'done';
  try {
    if (saved.state === 'CLEANUP') {
      await clearPublication(scoped, { ...saved.receipt, [publication]: saved.receipt.fileIdentity,
        [removal]: saved.receipt.removed });
      if (op.action === 'delete') ctx.ids.delete(op.item.key);
      else ctx.ids.set(op.item.key, saved.receipt.realId);
      return 'done';
    }
    const result = outcome(scoped, op, await adapter.inspect(scoped, op.item));
    if (result === 'absent') return result;
    if (result) {
      await transaction(ctx, () => confirm(ctx, op, result));
      if (op.action === 'delete') ctx.ids.delete(op.item.key);
      else ctx.ids.set(op.item.key, result.realId);
      await clearPublication(scoped, result);
      return 'done';
    }
  } catch {
    // A timeout, malformed proof or stale ownership cannot authorize another call.
  }
  await client.query(`
    UPDATE sample_data.operations SET state='RECOVERY_REQUIRED', error_code='AMBIGUOUS'
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND operation_key=$4 AND state='PENDING'`,
  [...scope(ctx), key]);
  return 'ambiguous';
}

/** Only trusted, frozen volumes and safe relative components.
 * @param {ExternalContext} ctx @param {string} file */
async function paths(ctx, file) {
  const parts = file.split('/');
  if (!/^[a-f0-9]{64}$/.test(ctx.operationKey)
    || parts.some(part => !/^[a-zA-Z0-9_-]+(?:\.[a-zA-Z0-9_-]+)*$/.test(part))) throw new Error('INVALID_PATH');
  const name = /** @type {string} */ (parts.pop());
  const volume = parts.shift() ?? 'root';
  const root = /** @type {Record<string,string>} */ (ctx.files)[volume];
  if (!root || !['root', 'mock', 'profile_files', 'company_uploads', 'recruitment_cvs'].includes(volume)) {
    throw new Error('INVALID_PATH');
  }
  let directory = root;
  for (const part of parts) {
    directory = join(directory, part);
    if (!(await fs.lstat(directory)).isDirectory()) throw new Error('INVALID_PATH');
  }
  return { target: join(directory, name), proof: join(directory, '.' + ctx.operationKey + '.pending') };
}

/** @param {string} path */
async function stat(path) {
  try {
    const info = await fs.lstat(path, { bigint: true });
    if (!info.isFile()) throw new Error('UNSAFE_FILE');
    return info;
  } catch (error) {
    if (error instanceof Error && 'code' in error && error.code === 'ENOENT') return;
    throw error;
  }
}

/** @param {import('node:fs').BigIntStats | undefined} file */
function fileIdentity(file) {
  if (!file?.ino) throw new Error('AMBIGUOUS');
  return fingerprint({ device: file.dev, inode: file.ino, birth: file.birthtimeNs });
}

/** @param {string} path */
async function checksum(path) {
  return createHash('sha256').update(await fs.readFile(path)).digest('hex');
}

/** Retrieve bytes staged before an interrupted link. PDF rendering embeds timestamps,
 * so a fresh render is not reliable evidence of the previous attempt.
 * @param {ExternalContext} ctx @param {string} file */
export async function stagedFile(ctx, file) {
  const { proof } = await paths(ctx, file);
  const path = await stat(proof) ? proof : proof + '.tmp';
  if (!await stat(path)) return;
  const { rows: [intent] } = await ctx.client.query(`
    SELECT receipt->>'expectedDigest' AS expected FROM sample_data.operations
    WHERE env=$1 AND scope_id=$2 AND generation=$3 AND operation_key=$4`,
  [...scope(ctx), ctx.operationKey]);
  const bytes = await fs.readFile(path);
  if (createHash('sha256').update(bytes).digest('hex') !== intent?.expected) throw new Error('CHECKSUM');
  return bytes;
}

/** A verified temporary file becomes an operation-specific witness. Publish
 * via an exclusive hard link. Replacement requires the original registered digest.
 * @param {ExternalContext} ctx @param {FileReceipt} result @param {Uint8Array} bytes @param {string} [previousDigest] */
export async function publishFile(ctx, result, bytes, previousDigest) {
  const { target, proof } = await paths(ctx, result.file);
  if (!previousDigest && await stat(target)) throw new Error('FILE_EXISTS');
  if (!await stat(proof)) {
    const staging = proof + '.tmp';
    const previous = await stat(staging);
    if (!previous) await fs.writeFile(staging, bytes, { flag: 'wx', mode: 0o600, flush: true });
    if (await checksum(staging) !== result.fingerprint) {
      if (!previous) await fs.unlink(staging);
      throw new Error('CHECKSUM');
    }
    await fs.rename(staging, proof);
  }
  if (await checksum(proof) !== result.fingerprint) throw new Error('CHECKSUM');
  const original = await stat(proof);
  if (!original?.ino) throw new Error('AMBIGUOUS');
  const identity = fileIdentity(original);
  if (previousDigest) {
    if (!(await stat(target)) || await checksum(target) !== previousDigest) throw new Error('FILE_CHANGED');
    const next = await stat(proof + '.next');
    if (!next) await fs.link(proof, proof + '.next');
    else if (fileIdentity(next) !== identity) throw new Error('AMBIGUOUS');
    await fs.rename(proof + '.next', target);
    // NTFS can restore the previous name's creation time on rename. Pin the
    // resulting identity only after proving both links still name our inode.
    const [file, witness] = await Promise.all([stat(target), stat(proof)]);
    if (!file || !witness || file.dev !== original.dev || file.ino !== original.ino
      || fileIdentity(witness) !== fileIdentity(file)
      || await checksum(target) !== result.fingerprint) throw new Error('AMBIGUOUS');
    return { ...result, [publication]: fileIdentity(file) };
  }
  await fs.link(proof, target);
  return { ...result, [publication]: identity };
}

/** @param {ExternalContext} ctx @param {FileReceipt} result @returns {Promise<Evidence>} */
export async function inspectPublication(ctx, result) {
  const { target, proof } = await paths(ctx, result.file);
  const [file, witness] = await Promise.all([stat(target), stat(proof)]);
  const empty = { byId: null, byNaturalKey: null, fingerprint: null, references: [] };
  if (!file) return { ...empty, absent: !witness || await checksum(proof) === result.fingerprint };
  if (!witness || !file.ino || witness.dev !== file.dev || witness.ino !== file.ino
    || await checksum(target) !== result.fingerprint) return empty;
  const row = { realId: result.realId };
  return {
    byId: row, byNaturalKey: row, fingerprint: result.fingerprint, references: [],
    file: result.file, proof: { ...result, operationKey: ctx.operationKey, [publication]: fileIdentity(file) },
  };
}

/** Keep the owned file as proof until the deletion receipt commits.
 * @param {ExternalContext} ctx @param {FileReceipt} result */
export async function removeFile(ctx, result) {
  const { target, proof } = await paths(ctx, result.file);
  if (await stat(proof) || !(await stat(target)) || await checksum(target) !== result.fingerprint) {
    throw new Error('FILE_CHANGED');
  }
  await fs.rename(target, proof);
  return removalProof(ctx, result);
}

/** @param {ExternalContext} ctx @param {FileReceipt} result */
export async function removalProof(ctx, result) {
  const { target, proof } = await paths(ctx, result.file);
  const identity = fileIdentity(await stat(proof));
  if (await stat(target) || await checksum(proof) !== result.fingerprint) throw new Error('AMBIGUOUS');
  return { ...result, [publication]: identity, [removal]: true, operationKey: ctx.operationKey };
}

/** @param {ExternalContext} ctx @param {Receipt} result */
export async function clearPublication(ctx, result) {
  if (!(publication in result)) return;
  if (!result.file) throw new Error('AMBIGUOUS');
  const { target, proof } = await paths(ctx, result.file);
  // The witness may already have been unlinked when a process stopped.
  // Require the originally committed file, even for a byte-identical replacement.
  const [file, witness] = await Promise.all([stat(target), stat(proof)]);
  if (removal in result && result[removal]) {
    if (file || (witness && (fileIdentity(witness) !== result[publication]
      || await checksum(proof) !== result.fingerprint))) throw new Error('AMBIGUOUS');
  } else if (fileIdentity(file) !== result[publication] || (witness && fileIdentity(witness) !== result[publication])
    || await checksum(target) !== result.fingerprint) throw new Error('AMBIGUOUS');
  if (witness) await fs.unlink(proof);
  await ctx.client.query(`
    UPDATE sample_data.operations SET state='DONE'
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND operation_key=$4 AND state='CLEANUP'`,
  [...scope(ctx), ctx.operationKey]);
}
