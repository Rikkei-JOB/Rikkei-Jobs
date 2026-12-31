import { listEntries, readDataset } from './store/registry.mjs';
import { flows, scenario } from './scenarios.mjs';
import { buildManifest } from './manifest.mjs';

/** @import { Manifest, Report, Environment } from './types.mjs' */
/** @import { SqlClient } from './store/registry.mjs' */

/** Return the private JSON document to the trusted launcher, never to stdout.
 * Resolve addresses from the canonical sample template, not arbitrary input fields.
 * @param {{client: SqlClient, env: Environment, verify: () => Promise<Report>}} ctx
 * @param {Manifest} manifest @returns {Promise<string>} */
export async function writeGuide({ client, env, verify }, manifest) {
  const scope = { env, scopeId: 'shared', generation: 1 };
  const report = await verify();
  if (report.exitCode || report.conflicts.length || report.version !== manifest.version ||
      report.counts.actual !== report.counts.expected) throw new Error('UNVERIFIED_CATALOG');
  const dataset = await readDataset(client, scope);
  if (dataset?.state !== 'READY' || dataset.version !== manifest.version || dataset.seed !== manifest.seed ||
      dataset.anchor !== manifest.anchor || dataset.size !== manifest.size) throw new Error('STALE_CATALOG');
  const template = buildManifest({ env, scope: 'shared', action: 'verify', dryRun: true,
    size: dataset.size, group: 'all' }, dataset);
  const entries = await listEntries(client, scope);
  const ids = new Map(entries.map(entry => [entry.key, entry.realId]));
  const supplied = new Map(manifest.items.map(item => [item.key, item.data.id]));
  if (entries.length !== report.counts.actual || supplied.size !== template.items.length ||
      template.items.some(({ key, data }) => ids.get(key) !== data.id || supplied.get(key) !== data.id) ||
      entries.some(e => e.version !== manifest.version)) throw new Error('INCOMPLETE_CATALOG');
  const accounts = template.items.filter(i => ['candidate','mentor','staff','hr'].includes(i.kind))
    .map(({ key, data }) => ({ key, id: ids.get(key), role: data.role, login: data.lmsCode ?? data.email }));
  const scenarios = Object.keys(flows).map(id => {
    const selected = scenario(id, template);
    return { id, records: selected.items.map(i => ({ key: i.key, id: ids.get(i.key) })) };
  });
  return JSON.stringify({ version: dataset.version, anchor: dataset.anchor, size: dataset.size,
    instructions: 'docs/sample-data/scenarios.md', accounts, scenarios }, null, 2);
}
