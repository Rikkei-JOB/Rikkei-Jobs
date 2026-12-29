import { createHash } from 'node:crypto';
import { toposort } from '../manifest.mjs';

/** @import { Entry, Finding, Item, Manifest, Observed, Operation, Plan, Request } from '../types.mjs' */
/** @import { Edge } from '../store/references.mjs' */
/**
 * @typedef {Record<string, unknown>} Row
 * @typedef {Entry & { env?: string, file?: string }} Registered
 * @typedef {Observed & { file?: string }} Inspection
 */

/** @param {unknown} value */
function canonical(value) {
  return JSON.stringify(value, (_, v) => {
    if (typeof v === 'bigint') return String(v);
    if (v && typeof v === 'object' && !Array.isArray(v)) {
      return Object.fromEntries(Object.keys(v).sort().map(key => [key, v[key]]));
    }
    return v;
  });
}

/**
 * Hash the persisted row, both on receipt and on inspection. Adapters opt
 * out only named top-level fields maintained by their service.
 * @param {Row} row
 * @param {string[]} [operationalFields]
 */
export function fingerprint(row, operationalFields = []) {
  const fields = Object.entries(row).filter(([key]) => !operationalFields.includes(key));
  return createHash('sha256').update(canonical(Object.fromEntries(fields))).digest('hex');
}

/** @param {Row | null} row */
function idOf(row) {
  const id = row?.id ?? row?.realId;
  return id == null ? null : String(id);
}

/** @param {Row} row */
function naturalKeys(row) {
  const keys = [];
  if (typeof row.email === 'string') keys.push('email:' + row.email.trim().toLowerCase());
  if (row.lmsCode != null) keys.push('lmsCode:' + String(row.lmsCode));
  return keys;
}

/**
 * For row adapters, pass all matches for the real ID and every unique key,
 * including case-insensitive email. Prefer any collision over an owned match.
 * @param {Item} item
 * @param {Entry | undefined} entry
 * @param {Row[]} rows
 * @param {Edge[]} references
 * @param {{ operationalFields?: string[], sameKey?: (a: Row, b: Row) => boolean }} [options]
 * @returns {Inspection}
 */
export function observeRows(item, entry, rows, references, { operationalFields, sameKey } = {}) {
  const realId = entry?.realId ?? idOf(item.data);
  const byId = rows.find(row => realId !== null && idOf(row) === realId) ?? null;
  const keys = new Set([...naturalKeys(item.data), ...naturalKeys(byId ?? {})]);
  const matches = rows.filter(row => naturalKeys(row).some(key => keys.has(key)) || sameKey?.(row, item.data));
  return {
    byId,
    byNaturalKey: matches.find(row => row !== byId) ?? matches[0] ?? null,
    fingerprint: byId && fingerprint(byId, operationalFields),
    references,
  };
}

/** @param {string} kind @param {string} id */
function identity(kind, id) {
  return canonical([kind, id]);
}

/**
 * Registry edges prove internal ownership only for the same real child
 * and parent in the currently selected scope and generation.
 * @param {Partial<Edge>} edge
 * @param {Registered} entry
 * @param {Map<string, Registered>} owners
 */
function internal(edge, entry, owners) {
  if (!edge?.relation || !edge.kind || edge.realId == null || edge.channel === 'runs') return false;
  if (edge.scopeId != null && edge.scopeId !== entry.scopeId) return false;
  if (edge.generation != null && edge.generation !== entry.generation) return false;
  return owners.get(identity(edge.kind, edge.realId))?.dependsOn.includes(entry.key);
}

/**
 * @param {Item} item
 * @param {Registered | undefined} entry
 * @param {Inspection | undefined} seen
 * @param {Map<string, Registered>} owners
 */
function conflict(item, entry, seen, owners) {
  if (!seen || typeof seen.byId !== 'object' || typeof seen.byNaturalKey !== 'object'
    || !Array.isArray(seen.references)) return 'UNINSPECTED';
  if (entry && (entry.group !== item.group || entry.kind !== item.kind
    || (idOf(item.data) ?? entry.realId) !== entry.realId)) return 'UNOWNED';
  if (seen.byId && (!entry || idOf(seen.byId) !== entry.realId)) return 'UNOWNED';
  if (seen.byNaturalKey && (!entry || !seen.byId || idOf(seen.byNaturalKey) !== entry.realId)) return 'UNOWNED';
  if (!seen.byId && seen.fingerprint !== null) return 'UNINSPECTED';
  if (seen.byId && (!seen.fingerprint || seen.fingerprint !== entry?.fingerprint)) return 'MODIFIED';
  if (entry?.file !== seen.file) return 'FILE_CHANGED';
  if (seen.references.some(edge => !entry || !internal(edge, entry, owners))) return 'REFERENCED';
}

/**
 * Pure diff over a single generation. The executor supplies listEntries for
 * all groups (including surplus entries) and inspection results by item key.
 * @param {Request} req
 * @param {Manifest} manifest
 * @param {Registered[]} entries
 * @param {Map<string, Inspection>} observed
 * @returns {Plan}
 */
export function plan(req, manifest, entries, observed) {
  const { dryRun, ...request } = req;
  const scopeId = req.scope === 'shared' ? 'shared' : req.runId;
  const scoped = entries.filter(e => e.scopeId === scopeId && (!e.env || e.env === req.env));
  const owners = new Map(scoped.map(e => [identity(e.kind, e.realId), e]));
  if (new Set(scoped.map(e => e.generation)).size > 1 || owners.size !== scoped.length
    || (req.scope === 'run' && req.action !== 'seed' && !req.runId)) {
    return { conflicts: [{ code: 'AMBIGUOUS_SCOPE' }], orderedOps: [], digest: fingerprint({ request, manifest }) };
  }

  const registered = new Map(scoped.map(e => [e.key, e]));
  const current = /** @type {Registered[]} */ (toposort(scoped));
  const desired = toposort(manifest.items);
  /** @param {Item} item */
  const selected = item => req.group === 'all' || item.group === req.group || item.group === 'shared';
  const targets = desired.filter(selected);
  const wanted = new Set(targets.map(item => item.key));
  /** @type {Map<string, Item>} */
  const relevant = new Map(current.filter(selected).map(e => [e.key, e]));
  for (const item of targets) relevant.set(item.key, item);

  // Traverse from unselected dependents to their entire foundation.
  const retained = new Set();
  for (const entry of current.toReversed()) {
    if (!selected(entry) || retained.has(entry.key)) {
      for (const key of entry.dependsOn) retained.add(key);
    }
  }

  /** @type {Finding[]} */
  const conflicts = [];
  const identities = new Set();
  for (const item of targets) {
    const keys = naturalKeys(item.data);
    const id = idOf(item.data) ?? registered.get(item.key)?.realId;
    if (id != null) keys.push('id:' + id);
    const tokens = keys.map(key => identity(item.kind, key));
    if (tokens.some(token => identities.has(token))) conflicts.push({ key: item.key, code: 'DUPLICATE_IDENTITY' });
    for (const token of tokens) identities.add(token);
  }
  const evidence = [];
  const destructive = req.action === 'clean' || req.action === 'reset';
  const readOnly = req.action === 'status' || req.action === 'verify';
  for (const [key, item] of relevant) {
    const entry = registered.get(key);
    const seen = observed.get(key);
    const code = conflict(item, entry, seen, owners);
    const mustExist = entry
      ? readOnly || destructive || !wanted.has(key) || retained.has(key)
      : req.action === 'verify';
    if (code) conflicts.push({ key, code });
    else if (mustExist && !seen?.byId) {
      conflicts.push({ key, code: 'MISSING' });
    } else if (retained.has(key) && item.group !== 'shared' && destructive) {
      conflicts.push({ key, code: 'REFERENCED' });
    }
    evidence.push({
      key, id: idOf(seen?.byId ?? null), natural: idOf(seen?.byNaturalKey ?? null),
      fingerprint: seen?.fingerprint, file: seen?.file,
      references: Array.isArray(seen?.references) ? seen.references.map(canonical).sort() : null,
    });
  }
  const digest = fingerprint({
    request, manifest: { ...manifest, items: targets }, entries: current, evidence, conflicts,
  });
  /** @type {Operation[]} */
  const orderedOps = [];
  if (conflicts.length || readOnly) {
    return { orderedOps, conflicts, digest };
  }

  if (destructive) {
    for (const entry of current.toReversed()) {
      if (!selected(entry)) continue;
      if (!retained.has(entry.key)) orderedOps.push({ action: 'delete', item: entry, entry });
      else if (!wanted.has(entry.key) || req.action === 'clean') {
        orderedOps.push({ action: 'preserve', item: entry, entry });
      }
    }
  }
  if (req.action !== 'clean') {
    for (const item of targets) {
      const entry = registered.get(item.key);
      if (!entry || (req.action === 'reset' && !retained.has(item.key))) {
        orderedOps.push({ action: 'create', item });
      } else if (!observed.get(item.key)?.byId) {
        // Reuse a missing registered ID. record() checks it against entry.
        orderedOps.push({ action: 'create', item, entry });
      } else if (req.action === 'update' && entry.version !== manifest.version && !retained.has(item.key)) {
        orderedOps.push({ action: 'update', item, entry });
      } else {
        orderedOps.push({ action: 'preserve', item, entry });
      }
    }
  }
  if (!destructive) {
    for (const entry of current) {
      if (selected(entry) && !wanted.has(entry.key)) orderedOps.push({ action: 'preserve', item: entry, entry });
    }
  }
  return { orderedOps, conflicts, digest };
}
