import { createHash } from 'node:crypto';

/** @import { SqlClient } from './store/registry.mjs' */
/** @import { Request, Environment, Size } from './types.mjs' */
/**
 * @typedef {{code: string, ok: boolean}} Check
 * @typedef {(code: string, ok: boolean) => void} AddCheck
 * @typedef {{connect: () => Promise<SqlClient & {release: (discard?: boolean) => void}>}} ConnectionPool
 * @typedef {object} HostEvidence Observations from the trusted host, never CLI flags.
 * @property {string} release
 * @property {string} revision
 * @property {boolean} writesEnabled
 * @property {boolean} healthy
 * @property {boolean} internalOnly
 * @property {string} campus
 * @property {string} mailHost
 * @property {number} mailPort
 * @property {boolean} sampleDeliveryEnabled Enabled on identity, recruitment and AI.
 * @property {boolean} mailhogHealthy
 * @property {boolean} mockHealthy
 * @property {string} meetProvider
 * @property {string} meetUrl
 * @property {string} aiProvider
 * @property {boolean} volumesReady
 * @property {number} availableBytes
 * @property {boolean} backupToolsReady
 *
 * @typedef {object} Target Pinned by the launcher for one release and database.
 * @property {Environment} env
 * @property {ConnectionPool} pool
 * @property {string} release
 * @property {string} revision Packaged commit, independent of the live host.
 * @property {boolean} allowWrites
 * @property {Record<Size,number>} requiredBytes
 * @property {(request: Request) => Promise<HostEvidence>} inspectHost Read-only host probe.
 */

// server/pom.xml and SHA-256 of the ordered [version, script, Flyway CRC32]
// triples for each service's db/migration. Identity uses the public schema.
const release = '1.0.0-SNAPSHOT';
const fingerprints = {
  ai: '6aff0f91697980a72da4e64b77894d60fe4b222f1ecc455e243b88d0ea6eac74',
  assessment: '850f44a68263480839a07f6e3da447e4a347efeb7dbc8dbc69b6fc46de9cd019',
  company: '2a59b9cd36ec289a315184d18b9eb0e67df1c7fe16b410f8d68eda41dc5b9a33',
  public: 'ec7e1aeb4ac98c32f7c3593c3da9385399a57f0c08f9e42c342397c66017d442',
  learning: '7ae984702fe7552863a847c91626830d04c0f882270f277845b751cac4a13f24',
  profile: '929f0a810e0e650325ab046dbf40ad09158963dcd6480cd196ef8dbf82269d6b',
  recruitment: '4134e8edbf7104d8b53875a36b7b4642f9e2bdfdb97b086b30be890a3c291b71',
};

/** @param {SqlClient} client @param {string} schema @param {string} expected */
async function matchesHistory(client, schema, expected) {
  const history = await client.query('SELECT to_regclass($1) AS name', [`${schema}.flyway_schema_history`]);
  if (!history.rows[0].name) return false;
  // Identifiers come exclusively from the packaged schema list. Flyway can
  // install migrations out of order and can add a schema-creation marker.
  const { rows } = await client.query(`
    SELECT version, script, checksum, type, success
      FROM "${schema}".flyway_schema_history
     WHERE type IS DISTINCT FROM 'SCHEMA' OR success IS NOT TRUE
     ORDER BY script COLLATE "C"`);
  if (rows.some(row => !row.success || row.type !== 'SQL')) return false;
  const migrations = rows.map(row => [row.version, row.script, row.checksum]);
  return createHash('sha256').update(JSON.stringify(migrations)).digest('hex') === expected;
}

/** @param {ConnectionPool} pool @param {AddCheck} check */
async function inspectDatabase(pool, check) {
  const client = await pool.connect();
  try {
    await client.query('BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY');
    const { rows } = await client.query("SELECT current_setting('server_version_num')::int / 10000 AS major");
    check('POSTGRES_VERSION', rows[0].major === 16);
    for (const [schema, expected] of Object.entries(fingerprints)) {
      check(`FLYWAY_${schema.toUpperCase()}`, await matchesHistory(client, schema, expected));
    }
    await client.query('ROLLBACK');
    client.release();
  } catch (error) {
    // Discard aborted connections without returning an open transaction to the pool.
    client.release(true);
    throw error;
  }
}

/** @param {Target} target @param {Request} req @returns {Promise<Check[]>} */
export async function preflight(target, req) {
  /** @type {Check[]} */
  const checks = [];
  /** @type {AddCheck} */
  const check = (code, ok) => { checks.push({ code, ok: ok === true }); };
  check('TARGET_MISMATCH', target.env === req.env);
  try {
    await inspectDatabase(target.pool, check);
  } catch {
    check('DATABASE_UNAVAILABLE', false);
  }
  try {
    const host = await target.inspectHost(req);
    check('RELEASE_MISMATCH', target.release === release && host.release === release
      && /^[a-f0-9]{40}$/.test(target.revision) && host.revision === target.revision);
    check('WRITES_DISABLED', target.allowWrites === true && host.writesEnabled === true);
    check('SERVICE_UNHEALTHY', host.healthy);
    check('PORTS_EXPOSED', host.internalOnly);
    check('CAMPUS_UNSAFE', host.campus === 'mock');
    check('SAMPLE_DELIVERY_DISABLED', host.sampleDeliveryEnabled);
    check('MAIL_UNSAFE', host.mailHost === 'mailhog' && host.mailPort === 1025 && host.mailhogHealthy);
    check('MOCK_UNSAFE', host.mockHealthy === true && host.meetProvider === 'mock'
      && host.meetUrl === 'http://mock:9000' && host.aiProvider === 'mock');
    check('VOLUME_UNAVAILABLE', host.volumesReady);
    const required = target.requiredBytes?.[req.size];
    check('DISK_INSUFFICIENT', Number.isSafeInteger(required) && required > 0
      && Number.isSafeInteger(host.availableBytes) && host.availableBytes >= required);
    check('BACKUP_UNAVAILABLE', host.backupToolsReady);
  } catch {
    check('HOST_UNAVAILABLE', false);
  }
  return checks;
}

/** @param {Check[]} checks */
export function preflightReport(checks) {
  const conflicts = checks.filter(check => !check.ok).map(({ code }) => ({ code }));
  if (!checks.length) conflicts.push({ code: 'PREFLIGHT_MISSING' });
  return { exitCode: conflicts.length ? 4 : 0, conflicts };
}
