import { observeRows, fingerprint } from '../engine/plan.mjs';

/** @import { Adapters, InspectionContext } from '../engine/verify.mjs' */
/** @import { SqlClient } from '../store/registry.mjs' */
/** @import { Item } from '../types.mjs' */

const empty = async () => [];

/** Collections (scores, gaps, steps) use their owner's ID and an ordered image
 * of every member. Never replace the parent of a cascading foreign key.
 * @param {Adapters} registry @param {string} kind @param {string} relation
 * @param {string} id @param {string} columns @param {string} select
 * @param {(item:Item)=>unknown[]} values @param {boolean} [collection]
 * @param {(item:Item)=>[string,unknown[]]} [collision] */
export function registerRows(registry, kind, relation, id, columns, select, values, collection = false, collision) {
  const [schema, name] = relation.split('.');
  /** @param {SqlClient} client @param {Item} item @param {string} realId */
  async function read(client, item, realId) {
    const [where, args] = collision?.(item) ?? ['', []];
    return (await client.query(`SELECT ${id} AS id, jsonb_agg(t ORDER BY to_jsonb(t)::text) AS members
      FROM ${relation} t WHERE ${id}=$1 ${where} GROUP BY ${id}`, [realId, ...args])).rows;
  }
  registry.set(kind, {
    rule: { table: { schema, name, id }, sources: [], crossDomain: empty, campus: empty, files: empty, runs: empty },
    async inspect(ctx, item) {
      const { client, entries } = /** @type {InspectionContext} */ (ctx);
      const entry = entries.get(item.key);
      const rows = await read(client, item, entry?.realId ?? String(item.data.id));
      return observeRows(item, entry, rows, [], { sameKey: () => true });
    },
    async apply(ctx, { action, item, entry }) {
      const { client, ids } = /** @type {InspectionContext} */ (ctx);
      const realId = String(item.data.id ?? entry?.realId);
      if (item.dependsOn.some(dep => !ids.has(dep))) throw new Error('MISSING_OWNER');
      const before = await read(client, item, realId);
      if (action === 'create' ? before.length : entry?.realId !== realId || before.length !== 1 ||
          before[0].id !== realId || fingerprint(before[0]) !== entry.fingerprint) throw new Error('MODIFIED');
      if (action === 'delete' || (collection && action === 'update')) {
        await client.query(`DELETE FROM ${relation} WHERE ${id}=$1`, [realId]);
        if (action === 'delete' && entry) return entry;
      }
      const update = collection || action !== 'update' ? '' : ` ON CONFLICT (${id}) DO UPDATE SET ` +
        columns.split(',').map(c => c + '=EXCLUDED.' + c).join(',');
      const saved = await client.query(`INSERT INTO ${relation} (${id},${columns}) SELECT $1,${select}${update}`,
        [realId, ...values(item)]);
      if (!saved.rowCount || (!collection && saved.rowCount !== 1)) throw new Error('INVALID_LEARNING_ROW');
      const [row] = await read(client, item, realId);
      return { realId, fingerprint: fingerprint(row) };
    },
    async verify(ctx, entry) {
      const { client } = /** @type {InspectionContext} */ (ctx);
      const rows = await read(client, entry, entry.realId);
      return rows.length === 1 && rows[0].id === entry.realId && fingerprint(rows[0]) === entry.fingerprint
        ? [] : [{ code: 'LEARNING_MISMATCH' }];
    },
  });
}

/** @param {Adapters} registry @param {string} kind @param {string[][]} links */
export function protect(registry, kind, links) {
  const adapter = registry.get(kind);
  if (!adapter) throw new Error('MISSING_ADAPTER');
  const { rule } = adapter;
  const sources = links.map(([table]) => {
    const [schema, name] = table.split('.');
    return { schema, name };
  });
  const sql = links.map(([table, column, child, id = 'id', match = '$1']) =>
    `SELECT '${table}' AS relation,${child ? "'" + child + "'" : 'NULL'} AS kind,
      ${child ? id + '::text' : 'NULL'} AS "realId" FROM ${table} WHERE ${column}=${match}`).join(' UNION ALL ');
  adapter.rule = { ...rule, sources: [...rule.sources, ...sources],
    async crossDomain(client, entry) {
      return [...await rule.crossDomain(client, entry), ...(await client.query(sql, [entry.realId])).rows];
    },
  };
}
