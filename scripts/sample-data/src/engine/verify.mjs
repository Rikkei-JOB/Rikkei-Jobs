import { listEntries, safeErrorCode } from '../store/registry.mjs';
import { references } from '../store/references.mjs';
import { audited, auditSchema, auditRules, externalLinks } from '../domain/references.mjs';
import { quotas, groups } from '../quotas.mjs';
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

// The same order applies to every subsequence on recovery. Keep the original
// order for other integrations and whenever a dependency crosses backwards.
const assets = ['companyLogo', 'profileImage', 'profilePdf', 'snapshot'];
/** @param {Operation[]} ops @param {Adapters} adapters */
export function orderSeed(ops, adapters) {
  const ranks = new Map();
  for (const { item, action } of ops) {
    if (action !== 'create' && action !== 'preserve') return ops;
    const adapter = adapterFor(adapters, item.kind);
    const rank = assets.indexOf(item.kind) + 1;
    if (adapter.external && !(adapter.fileOnly && rank) || rank && !adapter.fileOnly ||
        item.dependsOn.some(key => ranks.get(key) > rank)) return ops;
    ranks.set(item.key, rank);
  }
  return ops.toSorted((a, b) => ranks.get(a.item.key) - ranks.get(b.item.key));
}

/** @param {InspectionContext} ctx @param {Request} req @param {Manifest} manifest
 * @param {Adapters} adapters @param {Map<string, GuardRule>} rules */
export async function inspect(ctx, req, manifest, adapters, rules) {
  if (audited.has(adapters)) {
    auditRules(adapters);
    await auditSchema(ctx.client);
  }
  const entries = await refreshEntries(ctx);
  /** @type {Map<string, Item>} */
  const all = new Map(ctx.entries);
  for (const item of manifest.items) all.set(item.key, item);
  /** @type {Map<string, Observation>} */
  const observed = new Map();
  const metadata = new Map();
  const outside = audited.has(adapters) ? await externalLinks(ctx, [...all.values()]) : new Map();
  for (const [key, item] of all) {
    if (!rules.has(item.kind)) throw new Error('MISSING_ADAPTER');
    const entry = ctx.entries.get(key);
    const seen = await adapterFor(adapters, item.kind).inspect(ctx, item);
    if (outside.has(key)) seen.references.push(outside.get(key));
    if (entry && Array.isArray(seen?.references)) {
      const edges = await references(ctx.client, entry, rules, metadata);
      const links = [...seen.references, ...edges];
      // Only a freshly checked private generation can attest to the exact
      // login session and derived search rows produced by its own warmup.
      const pristine = req.scope === 'run' && req.dryRun &&
        'pristine' in ctx.internal && ctx.internal.pristine === true;
      const derived = /^(public\.login_sessions|company\.(candidate_index|match_scores|candidate_sync_state))(\.|$)/;
      observed.set(key, { ...seen, references: pristine
        ? links.filter(edge => !('relation' in edge && typeof edge.relation === 'string' && derived.test(edge.relation))) : links });
    } else {
      observed.set(key, seen);
    }
  }
  const result = plan(req, manifest, entries, observed);
  // Subset adapter fixtures exercise individual domains. Only a complete
  // shared configuration can be published by the catalog writer.
  if (req.action === 'verify' && req.scope === 'shared' && req.group === 'all' &&
      audited.has(adapters) && Object.keys(quotas[manifest.size]).every(k => manifest.items.some(i => i.kind === k)) &&
      !result.conflicts.length) {
    result.conflicts.push(...await checkShared({ ...ctx, manifest }));
  }
  if (req.action === 'seed') result.orderedOps = orderSeed(result.orderedOps, adapters);
  return {
    plan: result, observed,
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

/** Read inside the executor's existing snapshot, never issue tickets or export documents.
 * @param {InspectionContext & {manifest: Manifest}} ctx @returns {Promise<Finding[]>} */
export async function checkShared({ client, manifest, entries }) {
  const expected = quotas[manifest.size];
  const invalid = [{ code: 'INCOMPLETE_CATALOG' }];
  const counts = new Map();
  for (const item of manifest.items) {
    const entry = entries.get(item.key);
    if (!entry || entry.kind !== item.kind || entry.group !== item.group || entry.version !== manifest.version ||
        entry.realId !== item.data.id || entry.dependsOn.length !== item.dependsOn.length ||
        item.dependsOn.some((dep, i) => dep !== entry.dependsOn[i] || !entries.has(dep))) return invalid;
    const bucket = item.group + '/' + item.kind;
    counts.set(bucket, (counts.get(bucket) ?? 0) + 1);
  }
  if (entries.size !== manifest.items.length || counts.get('shared/staff') !== 1) return invalid;
  for (const [kind, quota] of Object.entries({ ...expected, profile: expected.candidate, cv: expected.candidate,
    profilePdf: expected.candidate, profileImage: expected.candidate, snapshot: expected.application })) {
    if (quota.some((n, i) => counts.get(groups[i] + '/' + kind) !== n)) return invalid;
  }
  const apps = manifest.items.filter(i => i.kind === 'application').map(i => i.data.id);
  const { rows: [stats] } = await client.query(`SELECT
    count(DISTINCT a.status)::int AS stages,
    count(DISTINCT o.status)::int AS offers,
    count(DISTINCT date_trunc('month',a.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh'))::int AS months,
    bool_or(s.status='SCHEDULED' AND t.start_at > $2::date::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh') AS scheduled
    FROM recruitment.applications a LEFT JOIN recruitment.offers o ON o.application_id=a.id
    LEFT JOIN recruitment.interview_rounds r ON r.application_id=a.id
    LEFT JOIN recruitment.interview_schedules s ON s.round_id=r.id
    LEFT JOIN recruitment.interview_slots t ON t.id=s.slot_id
    WHERE a.id=ANY($1::uuid[])`, [apps, manifest.anchor]);
  return stats.stages === 7 && stats.offers === 5 && stats.months === 12 && stats.scheduled
    ? [] : [{ code: 'INCOMPLETE_HISTORY' }];
}
