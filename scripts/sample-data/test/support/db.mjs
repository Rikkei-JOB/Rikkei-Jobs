import { randomBytes } from 'node:crypto';
import { readFile, readdir } from 'node:fs/promises';
import { crc32 } from 'node:zlib';
import { PostgreSqlContainer } from '@testcontainers/postgresql';
import { Pool } from 'pg';

class LocalPostgres extends PostgreSqlContainer {
  constructor() {
    super('postgres:16-alpine');
    // Testcontainers' public port API does not offer an address parameter.
    this.hostConfig.PortBindings['5432/tcp'][0].HostIp = '127.0.0.1';
  }
}

/** @param {(pool: Pool, container: import('@testcontainers/postgresql').StartedPostgreSqlContainer) => Promise<void>} fn */
export async function withDb(fn) {
  const container = await new LocalPostgres().withPassword(randomBytes(32).toString('hex')).start();
  try {
    const pool = new Pool({
      host: '127.0.0.1', port: container.getPort(), database: container.getDatabase(),
      user: container.getUsername(), password: container.getPassword(),
    });
    try {
      await fn(pool, container);
    } finally {
      await pool.end();
    }
  } finally {
    await container.stop();
  }
}

// Synthetic Flyway history from this checkout, without running any business DDL.
export async function compatibleTarget(pool) {
  for (const schema of ['public', 'ai', 'assessment', 'company', 'learning', 'profile', 'recruitment']) {
    const service = schema === 'public' ? 'identity' : schema;
    const dir = new URL(`../../../../server/services/${service}-service/src/main/resources/db/migration/`, import.meta.url);
    if (schema !== 'public') await pool.query(`CREATE SCHEMA "${schema}"`);
    await pool.query(`CREATE TABLE "${schema}".flyway_schema_history (
      version text, type text, script text, checksum integer, success boolean
    )`);
    for (const script of await readdir(dir)) {
      const match = /^V([\d._]+)__.*\.sql$/.exec(script);
      if (!match) continue;
      const sql = await readFile(new URL(script, dir), 'utf8');
      const checksum = crc32(sql.replace(/^\uFEFF/, '').replace(/[\r\n]/g, '')) | 0;
      await pool.query(`INSERT INTO "${schema}".flyway_schema_history
        VALUES ($1, 'SQL', $2, $3, true)`, [match[1].replaceAll('_', '.'), script, checksum]);
    }
  }
  return {
    pool, env: 'demo', release: '1.0.0-SNAPSHOT', revision: 'a'.repeat(40), allowWrites: true,
    requiredBytes: { compact: 100, full: 1000 },
    inspectHost: async () => ({
      release: '1.0.0-SNAPSHOT', revision: 'a'.repeat(40), writesEnabled: true,
      healthy: true, internalOnly: true,
      campus: 'mock', sampleDeliveryEnabled: true, mailHost: 'mailhog', mailPort: 1025, mailhogHealthy: true,
      mockHealthy: true, meetProvider: 'mock', meetUrl: 'http://mock:9000', aiProvider: 'mock',
      volumesReady: true, availableBytes: 1000, backupToolsReady: true,
    }),
  };
}
