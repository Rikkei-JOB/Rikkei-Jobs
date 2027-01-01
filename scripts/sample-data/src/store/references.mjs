/** @import { Entry } from '../types.mjs' */
/** @import { SqlClient } from './registry.mjs' */
/**
 * @typedef {{ relation: string, kind?: string, realId?: string,
 *   scopeId?: string, generation?: number, channel?: string }} Edge
 * @typedef {(client: SqlClient, entry: Entry) => Promise<Edge[]>} Probe
 * @typedef {{schema: string, name: string, id: string}} Table
 * @typedef {{ table: Table | null, crossDomain: Probe, campus: Probe, files: Probe, runs: Probe }} Rule
 * @typedef {{schema: string, name: string, constraint: string, local: string[], target: string[]}} ForeignKey
 */

const channels = /** @type {const} */ (['crossDomain', 'campus', 'files', 'runs']);

// Only trusted adapter rules and pg_catalog supply identifiers. All row
// values, including a real ID obtained from the ledger, are bound separately.
/** @param {string} identifier */
function quote(identifier) {
  if (!identifier) throw new Error('MISSING_REFERENCE_RULE');
  return '"' + identifier.replaceAll('"', '""') + '"';
}

/** @param {{schema: string, name: string}} table */
function qualified(table) {
  return quote(table.schema) + '.' + quote(table.name);
}

/**
 * Inspect every action, including CASCADE and SET NULL. Match composite
 * keys by ordinal and join to the real target row, even for alternate keys.
 * @param {SqlClient} client @param {Table} table
 * @returns {Promise<ForeignKey[]>}
 */
async function foreignKeys(client, table) {
  const { rows } = await client.query(`
    SELECT n.nspname AS schema, r.relname AS name, c.conname AS "constraint",
           array_agg(src.attname::text ORDER BY f.pos) AS local,
           array_agg(dst.attname::text ORDER BY f.pos) AS target
      FROM pg_catalog.pg_constraint c
      JOIN pg_catalog.pg_class r ON r.oid = c.conrelid
      JOIN pg_catalog.pg_namespace n ON n.oid = r.relnamespace
      CROSS JOIN LATERAL unnest(c.conkey, c.confkey) WITH ORDINALITY f(src, dst, pos)
      JOIN pg_catalog.pg_attribute src ON src.attrelid = c.conrelid AND src.attnum = f.src
      JOIN pg_catalog.pg_attribute dst ON dst.attrelid = c.confrelid AND dst.attnum = f.dst
     WHERE c.contype = 'f' AND c.confrelid = $1::regclass
     GROUP BY c.oid, n.nspname, r.relname, c.conname`, [qualified(table)]);
  return rows;
}

/**
 * Explicitly configure all four probes, including an empty probe for a
 * known non-applicable channel. A null table denotes a non-SQL resource.
 * @param {SqlClient} client
 * @param {Entry} entry
 * @param {Map<string, Rule>} rules Trusted adapter metadata keyed by kind.
 * @param {Map<string, ForeignKey[]>} [metadata] Fresh per inspection under the same locks or read snapshot.
 * @returns {Promise<Edge[]>}
 */
export async function references(client, entry, rules, metadata = new Map()) {
  const rule = rules.get(entry.kind);
  if (!rule || rule.table === undefined || channels.some(name => typeof rule[name] !== 'function')) {
    throw new Error('MISSING_REFERENCE_RULE');
  }

  /** @type {Edge[]} */
  const edges = [];
  if (rule.table !== null) {
    const target = rule.table;
    const id = quote(target.id);
    const name = qualified(target);
    const keys = metadata.get(name) ?? await foreignKeys(client, target);
    metadata.set(name, keys);
    for (const fk of keys) {
      const sources = [...rules].filter(([, source]) =>
        source.table?.schema === fk.schema && source.table.name === fk.name);
      // An unknown or ambiguous source cannot be claimed by matching an ID.
      const [kind, source] = sources.length === 1 ? sources[0] : [];
      const sourceId = source?.table ? 's.' + quote(source.table.id) + '::text' : 'NULL::text';
      const join = fk.local.map((column, i) =>
        's.' + quote(column) + ' = t.' + quote(fk.target[i])).join(' AND ');
      const { rows } = await client.query(`
        SELECT ${sourceId} AS "realId"
          FROM ${qualified(fk)} s JOIN ${qualified(target)} t ON ${join}
         WHERE t.${id} = $1`, [entry.realId]);
      const relation = [fk.schema, fk.name, fk.constraint].join('.');
      for (const { realId } of rows) edges.push({ relation, channel: 'foreignKey', kind, realId });
    }
  }

  for (const channel of channels) {
    const links = await rule[channel](client, entry);
    if (!Array.isArray(links) || links.some(edge => !edge?.relation)) throw new Error('MISSING_REFERENCE_RULE');
    for (const link of links) edges.push({ ...link, channel });
  }
  return edges;
}
