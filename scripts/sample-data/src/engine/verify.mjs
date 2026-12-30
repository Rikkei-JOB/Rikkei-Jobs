import { listEntries, safeErrorCode } from '../store/registry.mjs';
import { references } from '../store/references.mjs';
import { plan } from './plan.mjs';

/** @import { Context, Entry, Finding, Item, Manifest, Metrics, Operation, Report, Request } from '../types.mjs' */
/** @import { OwnedEntry } from '../store/registry.mjs' */
/** @import { GuardRule } from '../store/guard.mjs' */
/** @import { ApplyContext, Evidence, Writer } from './journal.mjs' */
/**
 * @typedef {Writer & {rule: GuardRule, writesSql?: boolean, resources?: (manifest: Manifest) => Item[]}} DomainAdapter
 * @typedef {Map<string, DomainAdapter>} Adapters
 * @typedef {ApplyContext & {entries: Map<string, OwnedEntry>, today: string}} InspectionContext
 * @typedef {Evidence & {bytes?: number, scheduledAt?: string}} Observation
 */

/** @param {Adapters} adapters @param {string} kind */
export function adapterFor(adapters, kind) {
  const adapter = adapters.get(kind);
  if (!adapter) throw new Error('MISSING_ADAPTER');
  return adapter;
}

/** @param {Item[]} items @param {Adapters} adapters */
export function rulesFor(items, adapters) {
  /** @type {Map<string, GuardRule>} */
  const rules = new Map();
  for (const { kind } of items) {
    if (rules.has(kind)) continue;
    const adapter = adapters.get(kind);
    const rule = adapter?.rule;
    if (!adapter || !rule || !Array.isArray(rule.sources)
      || (!rule.table && !(adapter.external === true && rule.table === null))
      || [rule.crossDomain, rule.campus, rule.files, rule.runs, adapter.inspect, adapter.apply, adapter.verify]
        .some(fn => typeof fn !== 'function')) throw new Error('MISSING_ADAPTER');
    rules.set(kind, rule);
  }
  return rules;
}

/** @param {InspectionContext} ctx */
export async function refreshEntries(ctx) {
  const entries = await listEntries(ctx.client, ctx);
  ctx.entries = new Map(entries.map(entry => [entry.key, entry]));
  ctx.ids = new Map(entries.map(entry => [entry.key, entry.realId]));
  return entries;
}

/** @param {Request} req @param {Item} item */
const selected = (req, item) => req.group === 'all' || item.group === 'shared' || item.group === req.group;

/** @param {InspectionContext} ctx @param {Request} req @param {Manifest} manifest
 * @param {Adapters} adapters @param {Map<string, GuardRule>} rules */
export async function inspect(ctx, req, manifest, adapters, rules) {
  const entries = await refreshEntries(ctx);
  /** @type {Map<string, Item>} */
  const all = new Map(ctx.entries);
  for (const item of manifest.items) all.set(item.key, item);
  /** @type {Map<string, Observation>} */
  const observed = new Map();
  for (const [key, item] of all) {
    if (!rules.has(item.kind)) throw new Error('MISSING_ADAPTER');
    const entry = ctx.entries.get(key);
    const seen = await adapterFor(adapters, item.kind).inspect(ctx, item);
    if (entry && Array.isArray(seen?.references)) {
      const edges = await references(ctx.client, entry, rules);
      observed.set(key, { ...seen, references: [...seen.references, ...edges] });
    } else {
      observed.set(key, seen);
    }
  }
  return {
    plan: plan(req, manifest, entries, observed), observed,
    entries: entries.filter(item => selected(req, item)),
    targets: manifest.items.filter(item => selected(req, item)),
  };
}

/** @param {Context} ctx @param {Entry[]} entries @param {Adapters} adapters @returns {Promise<Finding[]>} */
export async function verify(ctx, entries, adapters) {
  /** @type {Finding[]} */
  const findings = [];
  for (const entry of entries) {
    const adapter = adapters.get(entry.kind);
    if (!adapter?.verify) throw new Error('MISSING_ADAPTER');
    const checks = await adapter.verify(ctx, entry);
    if (!Array.isArray(checks)) throw new Error('INVALID_VERIFICATION');
    for (const check of checks) {
      findings.push({ key: entry.key, code: safeErrorCode(check?.code) ?? 'INVALID_VERIFICATION' });
    }
  }
  return findings;
}

/** Verify effects of one ordered stage before continuing. A reset may
 * delete and then recreate the same key within a single SQL transaction.
 * @param {InspectionContext} ctx @param {Operation[]} ops @param {Adapters} adapters */
export async function verifyStage(ctx, ops, adapters) {
  await refreshEntries(ctx);
  const changes = [];
  for (const [key, op] of new Map(ops.map(op => [op.item.key, op]))) {
    const entry = ctx.entries.get(key);
    if (op.action !== 'delete') {
      if (!entry) throw new Error('MISSING');
      changes.push(entry);
    } else {
      if (!op.entry) throw new Error('MISSING_OWNER');
      const entries = new Map(ctx.entries);
      entries.set(key, /** @type {OwnedEntry} */ (op.entry));
      const previous = { ...ctx, entries, ids: new Map(ctx.ids).set(key, op.entry.realId) };
      /** @type {Observation} */
      const seen = await adapterFor(adapters, op.item.kind).inspect(previous, op.item);
      if (entry || seen.byId !== null || seen.byNaturalKey !== null || seen.fingerprint !== null || seen.file != null
        || !Array.isArray(seen.references) || seen.references.length) throw new Error('DELETE_FAILED');
    }
  }
  return verify(ctx, changes, adapters);
}

const metrics = () => ({ created: 0, updated: 0, deleted: 0, preserved: 0, expected: 0, actual: 0 });

/** @param {Report['counts']} counts @param {Operation} op */
export function countChange(counts, op) {
  const kind = counts.byKind[op.item.kind] ??= metrics();
  for (const metric of [kind, counts]) metric[/** @type {const} */ (`${op.action}d`)]++;
}

/** @param {Operation[]} ops @param {Set<Operation>} [scheduled] */
export function countsFor(ops, scheduled) {
  /** @type {Report['counts']} */
  const counts = { ...metrics(), byKind: Object.create(null) };
  for (const op of ops) {
    if (!scheduled || scheduled.has(op)) countChange(counts, op);
    else if (op.action !== 'delete') countChange(counts, { ...op, action: 'preserve' });
    if (op.action !== 'delete') {
      for (const metric of [counts.byKind[op.item.kind], counts]) {
        metric.expected++;
        metric.actual++;
      }
    }
  }
  return counts;
}

/** @typedef {Report & {warnings?: Finding[], digest?: string}} ExecutionReport */
/** @param {ExecutionReport} report @param {Awaited<ReturnType<typeof inspect>>} state @param {string} today */
export function measurements(report, state, today) {
  report.bytes = 0;
  report.warnings = [];
  const counts = countsFor([]);
  for (const item of state.targets) {
    counts.expected++;
    (counts.byKind[item.kind] ??= metrics()).expected++;
  }
  for (const entry of state.entries) {
    const seen = state.observed.get(entry.key);
    if (!seen?.byId || String(seen.byId.id ?? seen.byId.realId) !== entry.realId) continue;
    counts.actual++;
    (counts.byKind[entry.kind] ??= metrics()).actual++;
    report.bytes += typeof seen.bytes === 'number' && Number.isSafeInteger(seen.bytes) && seen.bytes >= 0
      ? seen.bytes : Buffer.byteLength(JSON.stringify(seen.byId, (_, v) => typeof v === 'bigint' ? String(v) : v));
    // A schedule is supplied only for future demo appointments, not history.
    if (seen.scheduledAt && Date.parse(seen.scheduledAt) < Date.parse(today + 'T00:00:00+07:00')) {
      report.warnings.push({ code: 'SCHEDULE_EXPIRED', key: entry.key });
    }
  }
  report.counts = counts;
}
