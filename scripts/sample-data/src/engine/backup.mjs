import { createHash, randomUUID } from 'node:crypto';
import { createReadStream } from 'node:fs';
import fs from 'node:fs/promises';
import { isAbsolute, join, relative, sep } from 'node:path';
import { pipeline } from 'node:stream/promises';
import { isDeepStrictEqual } from 'node:util';
import { optionalLstat } from '../optional-lstat.mjs';
import { runIdPattern } from '../request.mjs';
import { forget, readDataset, record } from '../store/registry.mjs';
import { operationKey, transaction } from './journal.mjs';
import { fingerprint } from './plan.mjs';

/** @import { ApplyContext, Evidence, Writer } from './journal.mjs' */
/** @import { Operation, Receipt } from '../types.mjs' */
/** @import { Scope, OwnedEntry } from '../store/registry.mjs' */
/**
 * @typedef {Scope & {attemptId: string, version:string}} SnapshotScope
 * @typedef {{root: string, sha256: string, bytes: number}} Backup
 * @typedef {{root: string, metadata?: object, volumes: Record<string, string>, snapshotCampus: () => Promise<Buffer>,
 *   postgres: (mode: 'dump' | 'check', file: string) => Promise<void>}} Sources
 * @typedef {Writer & {compensate: (ctx: ApplyContext, op: Operation, receipt: Receipt,
 *   backup: Backup) => Promise<void>}} Recoverable
 */

const volumes = ['profile_files', 'company_uploads', 'recruitment_cvs', 'mock'];
const incomplete = () => new Error('INCOMPLETE');
const recovery = () => new Error('RECOVERY_REQUIRED');

/** @param {SnapshotScope} ctx */
function identity({ env, scopeId, generation, version, attemptId }) {
  if (!['local', 'demo', 'staging', 'ec2'].includes(env)
    || !(scopeId === 'shared' || runIdPattern.test(scopeId))
    || !Number.isInteger(generation) || generation < 1 || !runIdPattern.test(attemptId)
    || typeof version !== 'string' || !version) throw incomplete();
  return { env, scopeId, generation, version, attemptId };
}

/** @param {string} path */
async function directory(path) {
  if (!isAbsolute(path) || !(await fs.lstat(path)).isDirectory()) throw incomplete();
  return fs.realpath(path);
}

/** @param {string} parent @param {string} child */
function contains(parent, child) {
  const path = relative(parent, child);
  return !isAbsolute(path) && path !== '..' && !path.startsWith('..' + sep);
}

/** @param {string} path */
async function checksum(path) {
  const stat = await fs.lstat(path);
  if (!stat.isFile() || stat.nlink !== 1) throw incomplete();
  const hash = createHash('sha256');
  await pipeline(createReadStream(path), hash);
  return { sha256: hash.digest('hex'), bytes: stat.size };
}

/** Walk only actual directories, never paths read from a manifest.
 * @param {string} source @param {string} [target] @param {boolean} [campus] */
async function inventory(source, target, campus = false) {
  /** @type {Array<{path: string, bytes: number, sha256?: string}>} */
  const entries = [];
  /** @param {string} path */
  async function visit(path) {
    const file = join(source, path);
    // The live lease is renewed every ten seconds. Never restore an old
    // authorization token or let renewal invalidate a consistent archive.
    if (campus && /^sample-catalog\/lease\.json(?:\.tmp)?$/.test(path)) {
      const lease = await optionalLstat(file);
      if (lease && (!lease.isFile() || lease.nlink !== 1)) throw incomplete();
      return;
    }
    if ((await fs.lstat(file)).isDirectory()) {
      if (target) await fs.mkdir(join(target, path), { mode: 0o700 });
      entries.push({ path: path + '/', bytes: 0 });
      for (const name of (await fs.readdir(file)).sort()) {
        await visit(path ? path + '/' + name : name);
      }
    } else {
      entries.push({ path, ...await checksum(file) });
      if (target) {
        const copy = join(target, path);
        await fs.copyFile(file, copy, fs.constants.COPYFILE_EXCL);
        await fs.chmod(copy, 0o600);
      }
    }
  }
  await visit('');
  return entries;
}

/** @param {Buffer} data */
function checkCampus(data) {
  if (!Buffer.isBuffer(data)) throw incomplete();
  const { catalog, rows } = JSON.parse(data.toString('utf8'));
  if (!catalog || typeof catalog !== 'object' || !Array.isArray(rows)) throw incomplete();
}

/** The Campus API reports the live rows. The deployment backs up the file.
 * Both must describe the same enrollments, including in-memory changes.
 * @param {string} directory @param {Buffer} data */
export async function verifyCampusFile(directory, data) {
  checkCampus(data);
  const path = join(directory, 'enrollments.json');
  const stat = await fs.lstat(path);
  if (!stat.isFile() || stat.nlink !== 1 || await fs.realpath(path) !== path ||
      !isDeepStrictEqual(JSON.parse(await fs.readFile(path, 'utf8')), JSON.parse(data.toString()).rows)) {
    throw incomplete();
  }
}

/** @param {Buffer} data */
const digest = data => createHash('sha256').update(data).digest('hex');

/**
 * Called under the executor's write barrier. The host supplies the four
 * frozen mounts, a private destination, the live Campus export, and a
 * transport running scripts/snapshot.sh in the PostgreSQL container.
 * @param {SnapshotScope & {backup: Sources}} ctx @param {Scope} [scope]
 * @returns {Promise<Backup>}
 */
export async function snapshot(ctx, scope = ctx) {
  let staging;
  try {
    const meta = identity(ctx);
    if (scope.env !== meta.env || scope.scopeId !== meta.scopeId || scope.generation !== meta.generation) {
      throw incomplete();
    }
    const sources = ctx.backup;
    const root = await directory(sources.root);
    /** @type {Map<string, string>} */
    const paths = new Map();
    for (const name of volumes) {
      const path = await directory(sources.volumes[name]);
      if ([root, ...paths.values()].some(other => contains(other, path) || contains(path, other))) throw incomplete();
      paths.set(name, path);
    }

    staging = await fs.mkdtemp(join(root, '.partial-'));
    const dump = join(staging, 'database.dump');
    const campus = await sources.snapshotCampus();
    checkCampus(campus);
    await fs.writeFile(join(staging, 'campus.json'), campus, { mode: 0o600, flag: 'wx', flush: true });
    /** @type {Record<string, Awaited<ReturnType<typeof inventory>>>} */
    const assets = {};
    let bytes = campus.length;
    for (const [name, source] of paths) {
      assets[name] = await inventory(source, join(staging, name), name === 'mock');
      for (const entry of assets[name]) bytes += entry.bytes;
    }
    await sources.postgres('dump', dump);
    const database = await checksum(dump);
    if (database.bytes < 5) throw incomplete();
    await fs.chmod(dump, 0o600);
    await sources.postgres('check', dump);

    bytes += database.bytes;
    for (const [name, source] of paths) {
      if (!isDeepStrictEqual(assets[name], await inventory(source, undefined, name === 'mock'))) throw incomplete();
    }
    if (!campus.equals(await sources.snapshotCampus())) throw incomplete();

    const manifest = Buffer.from(JSON.stringify({
      format: 1, ...meta, metadata: sources.metadata, database, campus: { sha256: digest(campus), bytes: campus.length }, assets,
    }));
    await fs.writeFile(join(staging, 'manifest.json'), manifest, { mode: 0o600, flag: 'wx', flush: true });
    const backup = { root: staging, sha256: digest(manifest), bytes: bytes + manifest.length };
    await validateBackup(backup);
    const published = join(root, randomUUID());
    await fs.rename(staging, published);
    return { ...backup, root: published };
  } catch {
    if (staging) await fs.rm(staging, { recursive: true, force: true });
    throw incomplete();
  }
}

/** @param {Backup} backup @param {object} [expected] */
async function verifiedManifest(backup, expected) {
  try {
    const root = await directory(backup.root);
    const path = join(root, 'manifest.json');
    if (!(await fs.lstat(path)).isFile()) throw incomplete();
    const data = await fs.readFile(path);
    if (digest(data) !== backup.sha256) throw incomplete();
    const manifest = JSON.parse(data.toString('utf8'));
    if (expected !== undefined && !isDeepStrictEqual(manifest.metadata, expected)) throw incomplete();
    if (manifest.format !== 1
      || !isDeepStrictEqual(manifest.database, await checksum(join(root, 'database.dump')))
      || !isDeepStrictEqual(manifest.campus, await checksum(join(root, 'campus.json')))) throw incomplete();
    for (const name of volumes) {
      if (!isDeepStrictEqual(manifest.assets[name], await inventory(join(root, name)))) throw incomplete();
    }
    return identity(manifest);
  } catch {
    throw incomplete();
  }
}

/** @param {Backup} backup @param {object} [expected] */
export async function validateBackup(backup, expected = undefined) {
  await verifiedManifest(backup, expected);
}

/** @param {Evidence} seen @param {Receipt | undefined} expected */
function matches(seen, expected) {
  if (!Array.isArray(seen.references) || seen.references.length) return false;
  if (!expected) return seen.byId === null && seen.byNaturalKey === null
    && seen.fingerprint === null && !seen.file;
  /** @param {Record<string, unknown> | null} row */
  const same = row => (row?.id ?? row?.realId) != null && String(row?.id ?? row?.realId) === expected.realId;
  return !!seen.byId && same(seen.byId) && (seen.byNaturalKey === null || same(seen.byNaturalKey))
    && seen.fingerprint === expected.fingerprint && seen.file === expected.file;
}

/** @param {ApplyContext} ctx @param {Operation} op @param {Recoverable} adapter @param {Backup} backup */
async function reverse(ctx, op, adapter, backup) {
  const { item, action } = op;
  const prior = /** @type {OwnedEntry | undefined} */ (op.entry);
  if (!['create', 'update', 'delete'].includes(action) || (action !== 'create' && !prior)
    || (prior && (prior.env !== ctx.env || prior.scopeId !== ctx.scopeId || prior.generation !== ctx.generation))) {
    throw recovery();
  }
  const key = operationKey(ctx, op);
  const params = [ctx.env, ctx.scopeId, ctx.generation, key, ctx.version];
  const scoped = { ...ctx, operationKey: key };
  const external = adapter.external === true;
  const { rows: [saved] } = await ctx.client.query(`
    SELECT receipt FROM sample_data.operations
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND operation_key=$4
       AND version=$5 AND state='DONE' AND key=$6 AND action=$7 FOR UPDATE`, [...params, item.key, action]);
  const receipt = saved?.receipt;
  if (!receipt?.realId || !receipt.fingerprint || receipt.compensated || receipt.attemptId !== ctx.attemptId
    || receipt.kind !== item.kind || receipt.digest !== fingerprint({ op, external })) throw recovery();

  const { rows } = await ctx.client.query(`
    SELECT env, scope_id AS "scopeId", generation, key, kind, group_name AS "group",
           real_id AS "realId", version, fingerprint, file
      FROM sample_data.entries
     WHERE env=$1 AND scope_id=$2 AND generation=$3 AND (key=$4 OR (kind=$5 AND real_id=$6))
       FOR UPDATE`, [ctx.env, ctx.scopeId, ctx.generation, item.key, item.kind, receipt.realId]);
  const [owned] = rows;
  const deleted = action === 'delete';
  const expected = deleted ? prior : owned;
  if (rows.length !== (deleted ? 0 : 1) || !expected || expected.key !== item.key
    || expected.kind !== item.kind || expected.group !== item.group || expected.realId !== receipt.realId
    || expected.fingerprint !== receipt.fingerprint || (expected.file ?? undefined) !== receipt.file
    || (!deleted && expected.version !== ctx.version)) throw recovery();
  // Matching bytes and names alone cannot identify a replaced file.
  if ((receipt.file !== undefined || prior?.file !== undefined)
    && (!external || !receipt.file || typeof receipt.fileIdentity !== 'string'
      || !/^[a-f0-9]{64}$/.test(receipt.fileIdentity))) throw recovery();
  const seen = /** @type {Evidence} */ (await adapter.inspect(scoped, item));
  if (!matches(seen, deleted ? undefined : receipt)) throw recovery();

  // Keep the original evidence, but retire the forward digest so the
  // forward journal cannot redispatch a rolled-back or uncertain write.
  const { digest: forwardDigest, ...evidence } = receipt;
  const inverse = { ...evidence, forwardDigest };
  // Require the backend's own evidence, even for an absent deleted object.
  // Leave a durable marker before dispatching an inverse outside PostgreSQL.
  if (external) {
    const proof = /** @type {(Evidence['proof'] & {fileIdentity?: string}) | undefined} */ (seen.proof);
    if (seen.absent || !proof || proof.operationKey !== key || proof.realId !== receipt.realId
      || proof.fingerprint !== receipt.fingerprint || proof.file !== receipt.file
      || proof.fileIdentity !== receipt.fileIdentity) throw recovery();
    const marked = await ctx.client.query(`
      UPDATE sample_data.operations SET state='RECOVERY_REQUIRED', error_code='COMPENSATING', receipt=$7
       WHERE env=$1 AND scope_id=$2 AND generation=$3 AND operation_key=$4
         AND version=$5 AND state='DONE' AND receipt=$6`, [...params, receipt, inverse]);
    if (!marked.rowCount) throw recovery();
  }
  await adapter.compensate(scoped, op, receipt, backup);
  const after = /** @type {Evidence} */ (await adapter.inspect(scoped, item));
  if (!matches(after, action === 'create' ? undefined : prior)) throw recovery();
  // An empty lookup can also mean the backend lost its ownership witness.
  if (external && action === 'create' && (after.absent !== true || after.proof)) throw recovery();

  async function finish() {
    if (prior) await record(ctx.client, prior, owned);
    else await forget(ctx.client, owned);
    const done = await ctx.client.query(`
      UPDATE sample_data.operations SET state='DONE', error_code=NULL, receipt=$8
       WHERE env=$1 AND scope_id=$2 AND generation=$3 AND operation_key=$4
         AND version=$5 AND receipt=$6 AND state=$7`,
    [...params, external ? inverse : receipt, external ? 'RECOVERY_REQUIRED' : 'DONE',
      { ...inverse, compensated: true }]);
    if (!done.rowCount) throw recovery();
  }
  if (external) await transaction(ctx, finish);
  else await finish();
}

/**
 * Receipts are the original committed operations in execution order. Load
 * the authoritative result from the journal, never from a caller's payload.
 * The executor retains the write barrier. An adapter must explicitly support
 * conditional, single-object recovery and verify the result via inspect.
 * @param {ApplyContext & {adapters: Map<string, Recoverable>}} ctx
 * @param {Backup} backup @param {Operation[]} receipts
 */
export async function compensate(ctx, backup, receipts) {
  const meta = await verifiedManifest(backup);
  try {
    if (!isDeepStrictEqual(identity(ctx), meta) || (await readDataset(ctx.client, ctx))?.version !== ctx.version) {
      throw recovery();
    }
    for (const op of receipts.toReversed()) {
      const adapter = ctx.adapters.get(op.item.kind);
      if (!adapter?.compensate) throw recovery();
      if (adapter.external) {
        if (ctx.client.getTransactionStatus() !== 'I') throw recovery();
        await reverse(ctx, op, adapter, backup);
      } else {
        await transaction(ctx, () => reverse(ctx, op, adapter, backup));
      }
      if (op.entry) ctx.ids.set(op.item.key, op.entry.realId);
      else ctx.ids.delete(op.item.key);
    }
  } catch {
    throw recovery();
  }
}
