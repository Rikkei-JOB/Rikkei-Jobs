import { createHash, randomUUID } from 'node:crypto';
import * as fs from 'node:fs/promises';
import { join } from 'node:path';
import { PNG } from 'pngjs';
import { inspectPublication, publishFile, removalProof, removeFile, stagedFile } from './engine/journal.mjs';
import { sampleId } from './domain/people.mjs';

/** @import { Context, Entry, Item, Operation } from './types.mjs' */
/** @import { ExternalContext, FileReceipt } from './engine/journal.mjs' */
/** @import { InspectionContext, DomainAdapter } from './engine/verify.mjs' */
/** @typedef {{files: {recruitment_cvs:string}, internal:{urls:Record<string,string>,key:string}}} Host */

/** @param {string} value */
function uuid(value) {
  if (!/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(value)) throw new Error('INVALID_ID');
  return value;
}

/** @param {Buffer} bytes */
const digest = bytes => createHash('sha256').update(bytes).digest('hex');

/** @param {Buffer} pdf */
function validate(pdf) {
  if (!Buffer.isBuffer(pdf) || pdf.subarray(0, 5).toString() !== '%PDF-' ||
      !pdf.subarray(-128).includes('%%EOF')) throw new Error('INVALID_PDF');
}

/** Bind operations to the trusted deployment, never a caller-provided path.
 * @param {Host} host */
export function assets({ files, internal }) {
  return {
    /** @param {string} ownerId @param {string} cvId */
    async renderPdf(ownerId, cvId) {
      const endpoint = '/internal/samples/owners/' + uuid(ownerId) + '/cvs/' + uuid(cvId) + '/pdf';
      const response = await fetch(internal.urls['profile-service'] + endpoint, {
        headers: { 'X-Internal-Key': internal.key }, redirect: 'error', signal: AbortSignal.timeout(30000),
      });
      if (!response.ok || !response.headers.get('content-type')?.startsWith('application/pdf')) {
        throw new Error('CV_HTTP_' + response.status);
      }
      const pdf = Buffer.from(await response.arrayBuffer());
      validate(pdf);
      return pdf;
    },
    /** @param {string} applicationId @param {Buffer} pdf
     * @param {ExternalContext} [scope] @param {string} [previous] */
    async storeSnapshot(applicationId, pdf, scope, previous) {
      validate(pdf);
      const file = uuid(applicationId) + '.pdf';
      if (scope) {
        const receipt = { file: 'recruitment_cvs/' + file, realId: applicationId, fingerprint: digest(pdf) };
        return publishFile(scope, receipt, pdf, previous);
      }
      const tmp = join(files.recruitment_cvs, '.' + randomUUID());
      const handle = await fs.open(tmp, 'wx', 0o600);
      try {
        try {
          await handle.writeFile(pdf);
          await handle.sync();
        } finally {
          await handle.close();
        }
        await fs.link(tmp, join(files.recruitment_cvs, file));
        return { file, realId: applicationId, fingerprint: digest(pdf) };
      } finally {
        await fs.unlink(tmp);
      }
    },
  };
}

/** A stylized portrait drawn from a per-user palette, without external images.
 * @param {string} id */
export function avatar(id) {
  const seed = createHash('sha256').update(id).digest();
  const png = new PNG({ width: 128, height: 128 });
  const shirt = [40 + seed[0] % 140, 50 + seed[1] % 95, 95 + seed[2] % 110];
  const skin = [254 - seed[3] % 28, 202 - seed[3] % 48, 157 - seed[3] % 55];
  const hair = [48 + seed[4] % 45, 36, 45];
  for (let y = 0; y < 128; y++) for (let x = 0; x < 128; x++) {
    const dx = Math.abs(x - 64);
    let color = shirt.map(c => 188 + Math.round(c / 4));
    if (dx ** 2 + (y - 146) ** 2 < 62 ** 2) color = shirt;
    if (dx < 12 && y > 70 && y < 94) color = skin;
    if (dx ** 2 + (y - 50) ** 2 < 34 ** 2) color = hair;
    if ((dx / 30) ** 2 + ((y - 56) / 34) ** 2 < 1 && y > 36 + (x - 64) * (seed[5] % 2 ? .3 : -.3)) color = skin;
    if ((dx - 11) ** 2 + (y - 55) ** 2 < 8 || (dx < 9 && Math.abs(y - 72 + dx * dx / 20) < 1.4)) color = hair;
    png.data.set([...color, 255], 4 * (128 * y + x));
  }
  return PNG.sync.write(png);
}

/** @param {string} id */
function logo(id) {
  const seed = createHash('sha256').update(id).digest();
  const png = new PNG({ width: 128, height: 128 });
  for (let y = 0; y < 128; y++) for (let x = 0; x < 128; x++) {
    const radius = Math.abs(x - 64) + Math.abs(y - 64);
    const mark = radius < 18 || (radius > 28 && radius < 50 && Math.abs(x - 64) > 4);
    png.data.set(mark ? [255, 255, 255, 255] : [25 + seed[0] % 100, 45 + seed[1] % 90, 90 + seed[2] % 140, 255],
      4 * (128 * y + x));
  }
  return PNG.sync.write(png);
}

/** Resource keys and their dependencies are persisted, including for surplus deletes.
 * @param {Item} item */
function location(item) {
  if (item.kind === 'snapshot') {
    const realId = sampleId(item.dependsOn[0]);
    const cv = sampleId(item.dependsOn[2]);
    const owner = sampleId(item.dependsOn[2].replace('/cv/', '/profile/'));
    return { realId, owner, cv, file: 'recruitment_cvs/' + realId + '.pdf' };
  }
  const realId = sampleId(item.key);
  const owner = sampleId(item.dependsOn[0].replace('/cv/', '/profile/'));
  const cv = sampleId(item.dependsOn[0]);
  const file = item.kind === 'companyLogo' ? 'company_uploads/' + realId + '.png'
    : item.kind === 'profileImage' ? 'profile_files/' + realId + '.png' : 'mock/cvs/' + owner + '/' + cv + '.pdf';
  return { realId, owner, cv, file };
}

/** @param {string} path */
async function stat(path) {
  try { return await fs.lstat(path); }
  catch (err) {
    if (err instanceof Error && 'code' in err && err.code === 'ENOENT') return;
    throw err;
  }
}

/** @param {Context} ctx @param {string} file @param {boolean} create */
async function locate(ctx, file, create) {
  const [volume, ...parts] = file.split('/');
  const name = /** @type {string} */ (parts.pop());
  let dir = /** @type {Record<string,string>} */ (ctx.files)[volume];
  for (const part of parts) {
    dir = join(dir, part);
    if (create) await fs.mkdir(dir, { recursive: true, mode: 0o700 });
    const info = await stat(dir);
    if (info && !info.isDirectory()) throw new Error('UNSAFE_PATH');
  }
  return join(dir, name);
}

/** @param {Context} ctx @param {Item} item */
async function inspect(ctx, item) {
  const { realId, file } = location(item);
  const scoped = /** @type {ExternalContext & InspectionContext} */ (ctx);
  const path = await locate(ctx, file, false);
  const info = await stat(path);
  const entry = scoped.entries.get(item.key);
  const empty = { byId: null, byNaturalKey: null, fingerprint: null, references: [] };
  if (!info) {
    if (scoped.operationKey && entry) {
      const proof = await removalProof(scoped, { realId, file, fingerprint: entry.fingerprint });
      return { ...empty, proof };
    }
    return { ...empty, absent: true };
  }
  if (!info.isFile() || (!scoped.operationKey && info.nlink !== 1)) throw new Error('UNSAFE_FILE');
  const fingerprint = digest(await fs.readFile(path));
  const row = { realId };
  const seen = { byId: row, byNaturalKey: row, fingerprint, references: [], file, bytes: info.size };
  if (!scoped.operationKey) return seen;
  const { rows: [intent] } = await scoped.client.query(`
    SELECT receipt->>'expectedDigest' AS expected FROM sample_data.operations
    WHERE env=$1 AND scope_id=$2 AND generation=$3 AND operation_key=$4`,
  [scoped.env, scoped.scopeId, scoped.generation, scoped.operationKey]);
  const evidence = intent?.expected === fingerprint
    ? await inspectPublication(scoped, { realId, file, fingerprint }) : undefined;
  if (evidence?.proof) return evidence;
  return { ...seen, absent: info.nlink === 1 && entry?.fingerprint === fingerprint };
}

/** @param {Context} ctx @param {Operation} op */
async function apply(ctx, { action, item, entry }) {
  const scoped = /** @type {ExternalContext} */ (ctx);
  const plain = { ...scoped, operationKey: undefined };
  const { realId, file, cv, owner } = location(item);
  if (action !== 'create' && (!entry || entry.realId !== realId ||
      (await inspect(plain, item)).fingerprint !== entry.fingerprint)) {
    throw new Error('MODIFIED');
  }
  if (action === 'delete') return removeFile(scoped, /** @type {Entry & FileReceipt} */ (entry));
  await locate(ctx, file, true);
  const bytes = await stagedFile(scoped, file) ?? (item.kind === 'profileImage' ? avatar(realId)
    : item.kind === 'companyLogo' ? logo(realId)
    : item.kind === 'snapshot' ? await fs.readFile(await locate(ctx,
      entry ? file : 'mock/cvs/' + owner + '/' + cv + '.pdf', false))
    : await assets(/** @type {Host} */ (ctx)).renderPdf(owner, cv));
  const fingerprint = digest(bytes);
  // A PDF may vary on re-render. Pin the exact bytes before publishing the first link.
  const intent = await scoped.client.query(`
    UPDATE sample_data.operations SET receipt=receipt || jsonb_build_object('expectedDigest',$5::text)
    WHERE env=$1 AND scope_id=$2 AND generation=$3 AND operation_key=$4
      AND state IN ('PENDING','RECOVERY_REQUIRED')`,
  [scoped.env, scoped.scopeId, scoped.generation, scoped.operationKey, fingerprint]);
  if (!intent.rowCount) throw new Error('NO_INTENT');
  if (item.kind === 'snapshot') {
    return assets(/** @type {Host} */ (ctx)).storeSnapshot(realId, bytes, scoped, entry?.fingerprint);
  }
  return publishFile(scoped, { realId, file, fingerprint }, bytes, entry?.fingerprint);
}

/** @param {Context} ctx @param {Entry} entry */
async function verify(ctx, entry) {
  const seen = await inspect(ctx, entry);
  return seen.fingerprint === entry.fingerprint && seen.file === /** @type {Entry & FileReceipt} */ (entry).file &&
    entry.realId === location(entry).realId ? [] : [{ code: 'ASSET_MISMATCH' }];
}

const empty = async () => [];
/** @type {DomainAdapter} */
export const fileAdapter = {
  rule: { table: null, sources: [], crossDomain: empty, files: empty, runs: empty, campus: empty },
  external: true, fileOnly: true, inspect, apply, verify,
};
