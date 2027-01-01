import {
  clearPublication, confirm, history, intent, operationKey, reconcile, transaction,
} from './journal.mjs';

/** @import { Operation, Plan, Report } from '../types.mjs' */
/** @import { ApplyContext, Writer } from './journal.mjs' */
/** @import { OwnedEntry } from '../store/registry.mjs' */

const metrics = () => ({ created: 0, updated: 0, deleted: 0, preserved: 0, expected: 0, actual: 0 });

/** @param {Report} report @param {Operation} op @param {boolean} replay */
function count(report, op, replay) {
  const kind = report.counts.byKind[op.item.kind] ??= metrics();
  for (const counts of [report.counts, kind]) {
    if (op.action !== 'delete') counts.actual++;
    if (!replay) counts[/** @type {const} */ (`${op.action}d`)]++;
  }
}

/** @param {ApplyContext} ctx @param {Operation} op @param {string} realId */
function remember(ctx, op, realId) {
  if (op.action === 'delete') ctx.ids.delete(op.item.key);
  else ctx.ids.set(op.item.key, realId);
}

/** @param {ApplyContext} ctx @param {Operation} op @param {Writer | undefined} adapter */
function validate(ctx, op, adapter) {
  const entry = /** @type {OwnedEntry | undefined} */ (op.entry);
  if (entry && (entry.env !== ctx.env || entry.scopeId !== ctx.scopeId || entry.generation !== ctx.generation
    || entry.key !== op.item.key || entry.kind !== op.item.kind || entry.group !== op.item.group)) {
    throw new Error('WRONG_OWNER');
  }
  if (!entry && op.action !== 'create') throw new Error('MISSING_OWNER');
  if (op.action === 'preserve') return;
  if (!adapter?.apply || (adapter.external && !adapter.inspect)) throw new Error('MISSING_ADAPTER');
  if (adapter.external && ctx.client.getTransactionStatus() !== 'I') throw new Error('UNDURABLE_INTENT');
}

/** Ordered SQL can resolve IDs inside a transaction. Only independent external
 * operations can be run together, in either forward or reverse dependency order.
 * @param {Operation[]} ops @param {Map<string, Writer>} adapters */
export function* batches(ops, adapters) {
  /** @type {Operation[]} */
  let batch = [];
  let external = false;
  for (const op of ops) {
    const outside = adapters.get(op.item.kind)?.external === true;
    if (batch.length && (outside !== external || batch.length === (external ? 2 : 50)
      || (outside && batch.some(prev => prev.action !== op.action || prev.item.key === op.item.key
        || prev.item.dependsOn.includes(op.item.key) || op.item.dependsOn.includes(prev.item.key))))) {
      yield { batch, external };
      batch = [];
    }
    batch.push(op);
    external = outside;
  }
  if (batch.length) yield { batch, external };
}

/** @param {ApplyContext} ctx @param {Operation[]} batch @param {Map<string, Writer>} adapters
 * @param {Report} report */
async function sqlBatch(ctx, batch, adapters, report) {
  const before = new Map(batch.map(op => [op.item.key, ctx.ids.get(op.item.key)]));
  try {
    await transaction(ctx, async () => {
      for (const op of batch) {
        await intent(ctx, op, false);
        const writer = /** @type {Writer} */ (adapters.get(op.item.kind));
        const result = await writer.apply(ctx, op);
        await confirm(ctx, op, result);
        remember(ctx, op, result.realId);
      }
    });
  } catch (error) {
    for (const [key, value] of before) {
      if (value == null) ctx.ids.delete(key);
      else ctx.ids.set(key, value);
    }
    throw error;
  }
  for (const op of batch) count(report, op, false);
}

/** @param {ApplyContext} ctx @param {Operation[]} batch @param {Map<string, Writer>} adapters
 * @param {Report} report @param {Set<Operation>} pending */
async function externalBatch(ctx, batch, adapters, report, pending) {
  for (const op of batch) {
    if (!pending.has(op)) await intent(ctx, op, true);
  }
  const jobs = batch.map(op => ({
    op, writer: /** @type {Writer} */ (adapters.get(op.item.kind)),
    scoped: { ...ctx, operationKey: operationKey(ctx, op) },
  }));
  // Never release a lock with requests in flight. Settle receipts serially:
  // pg transactions on the same connection cannot overlap.
  const results = await Promise.allSettled(jobs.map(async job => job.writer.apply(job.scoped, job.op)));
  for (const [index, result] of results.entries()) {
    if (result.status === 'rejected') continue;
    const { op, scoped, writer } = jobs[index];
    await transaction(ctx, () => confirm(ctx, op, result.value));
    remember(ctx, op, result.value.realId);
    count(report, op, false);
    await clearPublication(scoped, result.value);
    if (writer.fileOnly) {
      const { byId, byNaturalKey, file, fingerprint } = /** @type {import('./journal.mjs').Evidence} */ (
        await writer.inspect(ctx, op.item));
      if (op.action === 'delete' ? byId || byNaturalKey || file || fingerprint
        : !byId || result.value.file !== file || result.value.fingerprint !== fingerprint) {
        throw new Error('FILE_CHANGED');
      }
    }
  }
  if (results.some(r => r.status === 'rejected')) throw new Error('EXTERNAL_INCOMPLETE');
}

/**
 * Called only after authorization, locked inspection and saveDataset. Pass a
 * connected pg client, the attempt UUID and the ID map for this generation.
 * For a caller-owned transaction, discard staged IDs on outer rollback.
 * @param {ApplyContext} ctx @param {Plan} plan @param {Map<string, Writer>} adapters
 * @returns {Promise<Report>}
 */
export async function applyPlan(ctx, plan, adapters) {
  const started = performance.now();
  /** @type {Report} */
  const report = {
    counts: { ...metrics(), byKind: {} }, conflicts: [...plan.conflicts],
    version: ctx.version, generation: ctx.generation,
    ...(ctx.scopeId === 'shared' ? {} : { runId: ctx.scopeId }),
    bytes: 0, elapsedMs: 0, phase: 'apply', exitCode: plan.conflicts.length ? 3 : 0,
  };
  if (plan.conflicts.length) return report;
  try {
    for (const op of plan.orderedOps) {
      validate(ctx, op, adapters.get(op.item.kind));
      const kind = report.counts.byKind[op.item.kind] ??= metrics();
      if (op.action !== 'delete') {
        report.counts.expected++;
        kind.expected++;
      }
    }
    const writes = plan.orderedOps.filter(op => op.action !== 'preserve');
    const { previous, created } = await history(ctx, writes, adapters);
    const pending = new Set();
    const remaining = [];
    for (const op of plan.orderedOps) {
      if (op.action === 'delete' && created.has(op.item.key)) continue;
      const saved = previous.get(op);
      if (op.action === 'preserve' || saved?.state === 'DONE') {
        remember(ctx, op, saved?.receipt.realId ?? op.entry?.realId);
        count(report, op, !!saved);
        continue;
      }
      if (saved) {
        const adapter = /** @type {Writer} */ (adapters.get(op.item.kind));
        const state = await reconcile({ ...ctx, adapter }, op);
        if (state === 'ambiguous') throw new Error('AMBIGUOUS');
        if (state === 'done') {
          count(report, op, true);
          continue;
        }
        pending.add(op);
      }
      remaining.push(op);
    }
    for (const { batch, external } of batches(remaining, adapters)) {
      if (external) await externalBatch(ctx, batch, adapters, report, pending);
      else await sqlBatch(ctx, batch, adapters, report);
    }
  } catch {
    report.exitCode = 5;
    report.phase = 'recovery';
    report.conflicts.push({ code: 'RECOVERY_REQUIRED' });
  }
  report.elapsedMs = Math.round(performance.now() - started);
  return report;
}
