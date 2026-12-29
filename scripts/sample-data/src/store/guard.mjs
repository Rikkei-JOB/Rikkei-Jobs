/** @import { Rule } from './references.mjs' */
/** @import { Scope, SqlClient } from './registry.mjs' */
/**
 * @typedef {{schema: string, name: string}} Relation
 * @typedef {Rule & {sources: Relation[]}} GuardRule
 * @typedef {(scope: Scope) => Promise<() => Promise<void>>} Freeze
 * @typedef {{freezeCampus: Freeze, freezeFiles: Freeze, freezeWriters?: Freeze}} Barriers
 */

/**
 * Each provider drains writers and holds its lease until release. A service
 * using a separate connection to write the guarded database also needs a
 * service-side barrier across the brief handover of SQL locks.
 * @template T
 * @param {Barriers} host @param {Scope} scope @param {boolean} serviceWrites
 * @param {() => Promise<T>} work
 */
export async function withBarriers(host, scope, serviceWrites, work) {
  const providers = [host.freezeCampus, host.freezeFiles];
  if (serviceWrites) {
    if (!host.freezeWriters) throw new Error('NO_BARRIER');
    providers.push(host.freezeWriters);
  }
  if (providers.some(provider => typeof provider !== 'function')) throw new Error('NO_BARRIER');

  /** @param {number} index @returns {Promise<T>} */
  async function acquire(index) {
    if (index === providers.length) return work();
    const release = await providers[index].call(host, scope);
    if (typeof release !== 'function') throw new Error('NO_BARRIER');
    try {
      return await acquire(index + 1);
    } finally {
      await release();
    }
  }
  return acquire(0);
}

/** @param {string} name */
function quote(name) {
  if (typeof name !== 'string' || !name || name.includes('\0')) throw new Error('UNSAFE_IDENTIFIER');
  return '"' + name.replaceAll('"', '""') + '"';
}

/** @param {Relation} table */
const qualified = table => quote(table.schema) + '.' + quote(table.name);

/** Include unregistered FK sources too, even cascades and alternate keys.
 * @param {SqlClient} client @param {string[]} targets */
async function foreignSources(client, targets) {
  const { rows } = await client.query(`
    SELECT DISTINCT n.nspname AS schema, t.relname AS name
      FROM pg_catalog.pg_constraint c
      JOIN pg_catalog.pg_class t ON t.oid=c.conrelid
      JOIN pg_catalog.pg_namespace n ON n.oid=t.relnamespace
     WHERE c.contype='f' AND c.confrelid=ANY($1::regclass[])`, [targets]);
  return rows.map(qualified);
}

/**
 * Use READ COMMITTED. Reinspection needs a snapshot taken *after* any
 * concurrent writer we waited on. SHARE ROW EXCLUSIVE allows pg_dump's
 * ACCESS SHARE reads and blocks writes to every declared probe source.
 * @param {SqlClient} client @param {GuardRule[]} rules @param {number} [timeout]
 */
export async function beginGuard(client, rules, timeout = 5000) {
  if (!Number.isInteger(timeout) || timeout < 1 || timeout > 30000) throw new Error('INVALID_TIMEOUT');
  await client.query('BEGIN ISOLATION LEVEL READ COMMITTED');
  await client.query("SELECT set_config('lock_timeout',$1,true)", [timeout + 'ms']);
  const targets = rules.flatMap(rule => rule.table ? [qualified(rule.table)] : []);
  const tables = new Set([...targets, ...rules.flatMap(rule => rule.sources.map(qualified)),
    ...await foreignSources(client, targets)]);
  if (!tables.size) return;
  // LOCK TABLE cannot bind identifiers. They come only from trusted rules or pg_catalog.
  await client.query('LOCK TABLE ' + [...tables].sort().join(', ') + ' IN SHARE ROW EXCLUSIVE MODE');
  // Catch a constraint installed in the interval between catalog read and lock.
  if ((await foreignSources(client, targets)).some(table => !tables.has(table))) {
    throw new Error('CHANGED_REFERENCES');
  }
}
