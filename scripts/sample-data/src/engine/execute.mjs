import { randomUUID } from 'node:crypto';
import { buildManifest } from '../manifest.mjs';
import { preflight, preflightReport } from '../preflight.mjs';
import { runIdPattern } from '../request.mjs';
import { beginGuard, withBarriers } from '../store/guard.mjs';
import {
  activeAttempt, confirmedKeys, finishAttempt, installRegistry, readDataset, saveDataset, startAttempt,
} from '../store/registry.mjs';
import { applyPlan, batches } from './apply.mjs';
import { snapshot, validateBackup } from './backup.mjs';
import { externalDeletes, history, operationKey, pendingOperations, reconcile, transaction } from './journal.mjs';
import { fingerprint } from './plan.mjs';
import {
  adapterFor, countChange, countsFor, inspect, measurements, refreshEntries, rulesFor, verify, verifyStage,
} from './verify.mjs';

/** @import { Finding, Manifest, Operation, Report, Request } from '../types.mjs' */
/** @import { Target } from '../preflight.mjs' */
/** @import { Attempt, Dataset, Scope } from '../store/registry.mjs' */
/** @import { Barriers, GuardRule } from '../store/guard.mjs' */
/** @import { Sources } from './backup.mjs' */
/** @import { Adapters, DomainAdapter, ExecutionReport, InspectionContext } from './verify.mjs' */
/**
 * @typedef {Barriers & {
 *   target: Target, version: string, seed: string, backup: Sources, files?: {root?: string}, internal?: object,
 *   withLock: (scope: Scope, fn: () => Promise<ExecutionReport>) => Promise<ExecutionReport>,
 *   run?: {runId: string, generation: number}, lockTimeoutMs?: number, approvedDigest?: string,
 *   buildManifest?: typeof buildManifest, today?: () => string
 * }} Host
 * @typedef {{host: Host, ctx: InspectionContext, req: Request, manifest: Manifest, adapters: Adapters,
 *   rules: Map<string, GuardRule>, dataset: Dataset | null, report: ExecutionReport}} Job
 * @typedef {InspectionContext['client']} Client
 */

const todayInVietnam = () => new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' }).format(new Date());

/** @param {Host} host @param {Request} req @returns {Scope | undefined} */
function scopeFor(host, req) {
  if (req.scope === 'shared' && !host.run && !req.runId) {
    return { env: req.env, scopeId: 'shared', generation: 1 };
  }
  const run = host.run;
  if (req.scope === 'run' && run && runIdPattern.test(run.runId) && Number.isInteger(run.generation)
    && run.generation > 0 && (req.runId === run.runId || (req.action === 'seed' && !req.runId))) {
    return { env: req.env, scopeId: run.runId, generation: run.generation };
  }
}

/** @param {ExecutionReport} report @param {Report['exitCode']} code @param {Finding[]} findings */
function fail(report, code, findings) {
  report.exitCode = code;
  report.conflicts.push(...findings);
  return report;
}

/** @param {Target} target @param {(client: Client) => Promise<ExecutionReport>} work
 * @param {number} [journalTimeoutMs] */
async function connected(target, work, journalTimeoutMs) {
  const client = /** @type {Client & {release: (discard?: boolean) => void}} */ (await target.pool.connect());
  const configure = "SELECT set_config('lock_timeout',$1,false)";
  let previous;
  try {
    if (journalTimeoutMs !== undefined) {
      // Journal work spans autocommit intents, confirmations and recovery.
      // A transaction-local setting would expire before the first dispatch.
      previous = (await client.query('SHOW lock_timeout')).rows[0].lock_timeout;
      await client.query(configure, [journalTimeoutMs + 'ms']);
    }
    return await work(client);
  } finally {
    let discard = client.getTransactionStatus() !== 'I';
    if (!discard && previous !== undefined) {
      try {
        await client.query(configure, [previous]);
      } catch {
        discard = true;
      }
    }
    client.release(discard);
  }
}

/** @param {Job} job */
async function preview({ ctx, req, manifest, adapters, rules, dataset, report }) {
  const state = await inspect(ctx, req, manifest, adapters, rules);
  measurements(report, state, ctx.today);
  report.digest = state.plan.digest;
  const check = req.action === 'verify';
  if (dataset && (await activeAttempt(ctx.client, ctx) || dataset.state === 'RECOVERY_REQUIRED'
    || (await pendingOperations(ctx)).length)) {
    fail(report, 5, [{ code: 'RECOVERY_REQUIRED' }]);
  }
  if (state.plan.conflicts.length) fail(report, report.exitCode || (check ? 5 : 3), state.plan.conflicts);
  if (check) {
    const findings = await verify(ctx, state.entries, adapters);
    if (findings.length) fail(report, report.exitCode || 5, findings);
  } else if (!report.exitCode && req.action !== 'status') {
    report.counts = countsFor(state.plan.orderedOps);
  }
  await ctx.client.query('ROLLBACK');
  return report;
}

/** Recover only the original command, before a fresh diff could confuse a
 * successful call with an unowned remote collision. Never infer absence.
 * @param {Job} job @param {Client} journal @param {Attempt | null} attempt */
async function resume({ ctx, manifest, adapters, dataset }, journal, attempt) {
  const pending = await pendingOperations(ctx);
  if (!attempt) {
    if (pending.length || dataset?.state === 'RECOVERY_REQUIRED' || dataset?.state === 'BUILDING') {
      throw new Error('NO_ATTEMPT');
    }
    return;
  }
  if (dataset?.version !== ctx.version) throw new Error('VERSION_MISMATCH');
  if (attempt.backup) await validateBackup(attempt.backup);
  const desired = new Map(manifest.items.map(item => [item.key, item]));
  const removed = pending.some(row => row.action === 'delete' && row.state === 'CLEANUP')
    ? await externalDeletes(ctx) : [];
  for (const change of pending) {
    /** @type {import('../types.mjs').Entry | undefined} */
    let entry = ctx.entries.get(change.key);
    if (change.state === 'CLEANUP') {
      if (change.action === 'delete') entry = removed.find(op => op.item.key === change.key)?.entry;
      else if (change.action === 'update') entry = { ...entry, ...change.previous };
      else entry = undefined;
    }
    const item = change.action === 'delete' ? entry : desired.get(change.key);
    const adapter = adapters.get(change.kind);
    if (change.attemptId !== ctx.attemptId || change.version !== ctx.version || !adapter?.external
      || !item || item.kind !== change.kind || !['create', 'update', 'delete'].includes(change.action)) {
      throw new Error('MISMATCHED_OPERATION');
    }
    const op = { action: change.action, item, entry };
    const state = await reconcile({ ...ctx, client: journal, adapter }, op);
    if (state === 'ambiguous') throw new Error('AMBIGUOUS');
  }
}

/** @param {DomainAdapter} adapter */
const serviceWrite = adapter => adapter.external === true && (adapter.writesSql === true || !!adapter.rule.table);

/** Skip committed operations when rebuilding a reset after interruption.
 * @param {Job} job @param {Operation[]} ops */
async function outstanding({ ctx, adapters }, ops) {
  const writes = ops.filter(op => op.action !== 'preserve');
  const { previous, created } = await history(ctx, writes, adapters);
  return writes.filter(op => previous.get(op)?.state !== 'DONE'
    && !(op.action === 'delete' && created.has(op.item.key)));
}

/** @param {Job} job @param {Client} journal @param {Operation[]} writes */
async function stages(job, journal, writes) {
  const { ctx, req, manifest, adapters, rules, host, report } = job;
  const guard = () => beginGuard(ctx.client, [...rules.values()], host.lockTimeoutMs);
  while (writes.length) {
    // Keep consecutive SQL batches in one transaction. Every independent
    // external batch must pass verification before any dependents run.
    const [{ external, batch }] = batches(writes, adapters);
    // Keep the SQL guard during independent file writes. Each pair of files still
    // has its own intents, confirmations and post-write verification.
    const first = batch[0];
    let independent = batch.length;
    if (external && adapterFor(adapters, first.item.kind).fileOnly) {
      const keys = new Set(batch.map(op => op.item.key));
      const parents = new Set(batch.flatMap(op => op.item.dependsOn));
      for (const next of writes.slice(independent)) {
        if (next.item.kind !== first.item.kind || next.action !== first.action || keys.has(next.item.key)
          || parents.has(next.item.key) || next.item.dependsOn.some(key => keys.has(key))) break;
        keys.add(next.item.key);
        next.item.dependsOn.forEach(key => parents.add(key));
        independent++;
      }
    }
    const boundary = external ? independent
      : writes.findIndex(op => adapterFor(adapters, op.item.kind).external === true);
    const stage = writes.splice(0, boundary < 0 ? writes.length : boundary);
    const handover = stage.some(op => serviceWrite(adapterFor(adapters, op.item.kind)));
    if (handover) await ctx.client.query('COMMIT');
    const result = await applyPlan(external ? { ...ctx, client: journal } : ctx,
      { orderedOps: stage, conflicts: [], digest: report.digest ?? '' }, adapters);
    if (result.exitCode) throw new Error('APPLY_FAILED');
    if (handover) await guard();
    const findings = await verifyStage(ctx, stage, adapters);
    if (findings.length) {
      report.conflicts.push(...findings);
      throw new Error('VERIFICATION_FAILED');
    }
    if (!writes.length) break;
    if (!external) {
      // Verify registered fingerprints before exposing any SQL results to
      // dependent services. Their reads require an actual commit.
      const staged = await inspect(ctx, req, manifest, adapters, rules);
      if (staged.plan.conflicts.length) {
        report.conflicts.push(...staged.plan.conflicts);
        throw new Error('VERIFICATION_FAILED');
      }
      await ctx.client.query('COMMIT');
      await guard();
    }
    const current = await inspect(ctx, req, manifest, adapters, rules);
    if (current.plan.conflicts.length || fingerprint({ writes }) !==
      fingerprint({ writes: await outstanding(job, current.plan.orderedOps) })) {
      report.conflicts.push(...current.plan.conflicts);
      throw new Error('CHANGED_PLAN');
    }
  }
}

/** @param {Job} job @param {Client} journal */
async function guarded(job, journal) {
  const { ctx, req, manifest, adapters, rules, dataset, host, report } = job;
  const { env, scopeId, generation, version, client } = ctx;
  const scope = { env, scopeId, generation };
  const { seed, size, anchor } = manifest;
  const building = { ...scope, version, seed, size, anchor, state: 'BUILDING' };
  await beginGuard(client, [...rules.values()], host.lockTimeoutMs);
  await refreshEntries(ctx);
  const attempt = await activeAttempt(client, ctx);
  const inputDigest = fingerprint({ req, manifest, scope });
  report.phase = 'recovery';
  if (attempt) {
    if (attempt.inputDigest !== inputDigest || (!attempt.backup && req.action !== 'seed')) {
      return fail(report, 5, [{ code: 'ATTEMPT_MISMATCH' }]);
    }
    ctx.attemptId = attempt.attemptId;
    // Reconciliation itself can record a receipt or remove a file witness.
    // A stale approval must not authorize even that first recovery step.
    if (host.approvedDigest !== undefined) {
      const review = await inspect(ctx, req, manifest, adapters, rules);
      if (review.plan.digest !== host.approvedDigest) {
        return fail(report, 3, [{ code: 'PLAN_CHANGED' }]);
      }
    }
  }
  await resume(job, journal, attempt);
  report.phase = 'plan';
  const state = await inspect(ctx, req, manifest, adapters, rules);
  measurements(report, state, ctx.today);
  report.digest = state.plan.digest;
  if (state.plan.conflicts.length) return fail(report, 3, state.plan.conflicts);
  if (!attempt && host.approvedDigest !== undefined && host.approvedDigest !== report.digest) {
    return fail(report, 3, [{ code: 'PLAN_CHANGED' }]);
  }

  if (attempt) {
    // A prior receipt can be durable even if its domain verification failed
    // or the process stopped before verifying it.
    report.phase = 'recovery';
    const done = await confirmedKeys(client, ctx, ctx.attemptId);
    const deleted = (await externalDeletes(ctx)).filter(({ item }) => {
      if (!rules.has(item.kind)) throw new Error('UNGUARDED_DELETE');
      // Reset may already have replaced this key. Verify its new owner below.
      return !ctx.entries.has(item.key) || !done.has(operationKey(ctx, { action: 'create', item }));
    });
    if (deleted.length) await verifyStage(ctx, deleted, adapters);
    const external = state.entries.filter(item => adapterFor(adapters, item.kind).external
      && (done.has(operationKey(ctx, { action: 'create', item }))
        || done.has(operationKey(ctx, { action: 'update', item }))));
    const findings = await verify(ctx, external, adapters);
    if (findings.length) return fail(report, 5, findings);
  }
  const ops = state.plan.orderedOps;
  const writes = attempt ? await outstanding(job, ops) : ops.filter(op => op.action !== 'preserve');
  if (!attempt && !writes.length) {
    report.counts = countsFor(ops);
    await client.query('ROLLBACK');
    return report;
  }
  if (!attempt) {
    if (!dataset) {
      // Publish the schema on this connection. A transaction which previously
      // saw no namespace can retain that catalog result across another
      // connection's DDL. Recheck after reacquiring the released locks.
      report.phase = 'registry';
      await installRegistry(client);
      await client.query('COMMIT');
      await beginGuard(client, [...rules.values()], host.lockTimeoutMs);
      const fresh = await inspect(ctx, req, manifest, adapters, rules);
      if (fresh.plan.digest !== report.digest) {
        return fail(report, 3, fresh.plan.conflicts.length ? fresh.plan.conflicts : [{ code: 'PLAN_CHANGED' }]);
      }
    }
    report.phase = 'backup';
    const backup = req.action === 'seed' ? undefined : await snapshot({ ...ctx, backup: host.backup });
    report.phase = 'registry';
    await transaction({ ...ctx, client: journal }, async () => {
      await saveDataset(journal, building);
      await startAttempt(journal, ctx, { attemptId: ctx.attemptId, inputDigest, backup });
    });
  }

  report.phase = 'apply';
  try {
    await stages(job, journal, [...writes]);
    report.phase = 'verify';
    const action = req.action === 'clean' ? 'status' : 'verify';
    const final = await inspect(ctx, { ...req, action }, manifest, adapters, rules);
    const findings = [...final.plan.conflicts, ...await verify(ctx, final.entries, adapters)];
    const counts = countsFor(ops, new Set(writes));
    if (findings.length || final.entries.length !== counts.expected) {
      report.conflicts.push(...findings);
      throw new Error('VERIFICATION_FAILED');
    }
    await finishAttempt(client, ctx, ctx.attemptId);
    await saveDataset(client, { ...building, state: 'READY' });
    await client.query('COMMIT');
    measurements(report, final, ctx.today);
    report.counts = counts;
    report.phase = 'complete';
    return report;
  } catch {
    if (client.getTransactionStatus() !== 'I') await client.query('ROLLBACK');
    // A lost COMMIT reply may already have finished the attempt. Never
    // overwrite a subsequently confirmed state or restore shared rows.
    if ((await activeAttempt(journal, ctx))?.attemptId === ctx.attemptId) {
      await saveDataset(journal, { ...building, state: 'RECOVERY_REQUIRED', errorCode: 'RECOVERY_REQUIRED' });
    }
    report.phase = 'recovery';
    // A mixed stage may have committed some effects before a later error.
    // Count only receipts for operations actually scheduled by this invocation.
    await client.query('BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY');
    const partial = await inspect(ctx, req, manifest, adapters, rules);
    measurements(report, partial, ctx.today);
    const done = await confirmedKeys(client, ctx, ctx.attemptId);
    for (const op of writes) {
      if (done.has(operationKey(ctx, op))) countChange(report.counts, op);
    }
    return fail(report, 5, [{ code: 'RECOVERY_REQUIRED' }]);
  }
}

/** @param {Host} host @param {Request} req @param {Adapters} adapters
 * @param {Scope} scope @param {ExecutionReport} report @param {boolean} readOnly */
async function run(host, req, adapters, scope, report, readOnly) {
  report.phase = 'preflight';
  const checks = preflightReport(await preflight(host.target, req));
  if (checks.exitCode) {
    fail(report, 4, checks.conflicts);
    if (!readOnly || host.target.env !== req.env || checks.conflicts.some(f => f.code === 'DATABASE_UNAVAILABLE')) {
      return report;
    }
  }
  return connected(host.target, async client => {
    if (readOnly) await client.query('BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY');
    const dataset = await readDataset(client, scope);
    const today = (host.today ?? todayInVietnam)();
    const explicit = req.action === 'reset' || (!dataset && req.action === 'seed');
    const anchor = (explicit && req.anchor) || dataset?.anchor || today;
    // Resource expansion may attach physical dependencies to business items.
    const base = structuredClone((host.buildManifest ?? buildManifest)(req, { version: host.version, seed: host.seed, anchor }));
    // Physical assets need their own dependency edges and durable receipts, separate from business quotas.
    const kinds = new Set(base.items.map(item => item.kind));
    const extra = [...kinds].flatMap(kind => adapters.get(kind)?.resources?.(base) ?? []);
    const manifest = { ...base, items: [...base.items, ...extra] };
    if (manifest.version !== host.version || manifest.anchor !== anchor) throw new Error('MISMATCHED_MANIFEST');
    /** @type {InspectionContext} */
    const ctx = {
      ...scope, today, version: host.version, client, attemptId: randomUUID(), entries: new Map(), ids: new Map(),
      files: host.files ?? {}, internal: host.internal ?? {},
    };
    // Deleted surplus items still need their adapter's SQL and service
    // barriers while recovery verifies that they are actually absent.
    report.phase = 'recovery';
    const attempt = !readOnly && dataset && await activeAttempt(client, ctx);
    const deleted = attempt ? await externalDeletes({ ...ctx, attemptId: attempt.attemptId }) : [];
    report.phase = 'adapters';
    const rules = rulesFor([...manifest.items, ...await refreshEntries(ctx), ...deleted.map(op => op.item)], adapters);
    const job = { host, ctx, req, manifest, adapters, rules, dataset, report };
    if (readOnly) {
      report.phase = ['status', 'verify'].includes(req.action) ? req.action : 'preview';
      return preview(job);
    }
    report.phase = 'guard';
    const serviceWrites = [...rules.keys()].some(kind => serviceWrite(adapterFor(adapters, kind)));
    return withBarriers(host, scope, serviceWrites, () => connected(host.target, async journal => {
      try {
        return await guarded(job, journal);
      } finally {
        if (client.getTransactionStatus() !== 'I') await client.query('ROLLBACK');
      }
    }, host.lockTimeoutMs ?? 5000));
  });
}

/**
 * Called only with a validated request. A run launcher must already have
 * authorized the owner and supplied the isolated target and pinned generation.
 * @param {Host} host @param {Request} req @param {Adapters} adapters @returns {Promise<ExecutionReport>}
 */
export async function execute(host, req, adapters) {
  const started = performance.now();
  /** @type {ExecutionReport} */
  const report = {
    counts: countsFor([]), conflicts: [], version: host.version, bytes: 0, phase: 'request', exitCode: 0, elapsedMs: 0,
  };
  try {
    const scope = scopeFor(host, req);
    if (!scope) return fail(report, 2, [{ code: 'INVALID_SCOPE' }]);
    report.generation = scope.generation;
    if (req.scope === 'run') {
      req = { ...req, runId: scope.scopeId };
      report.runId = scope.scopeId;
    }
    const readOnly = req.dryRun !== false || req.action === 'status' || req.action === 'verify';
    const work = () => run(host, req, adapters, scope, report, readOnly);
    if (readOnly) return await work();
    report.phase = 'lock';
    return await host.withLock(scope, work);
  } catch {
    const failed = ['apply', 'verify', 'recovery', 'complete'].includes(report.phase);
    const code = failed ? 'RECOVERY_REQUIRED' : report.phase.toUpperCase() + '_FAILED';
    return fail(report, failed ? 5 : 4, [{ code }]);
  } finally {
    report.elapsedMs = Math.round(performance.now() - started);
  }
}
