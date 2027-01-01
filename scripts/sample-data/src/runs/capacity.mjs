import { mkdirSync, readdirSync, readFileSync, rmdirSync, unlinkSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

// RAM and disk in bytes, CPU in millicores. The host budget excludes unrelated
// workloads. Keep the durable reservation until retirement, including resets.
/**
 * @typedef {{ram: number, disk: number, cpu: number}} Measurements
 * @typedef {{peak: Measurements, limit: Measurements, reserve: Measurements, startupMs: number}} Budget
 * @typedef {{name: string, stateDir: string, capacity?: Budget}} Project
 */
/** @type {Array<keyof Measurements>} */
const dimensions = ['ram', 'disk', 'cpu'];
/** @param {number} value */
const positive = value => Number.isSafeInteger(value) && value > 0;
/** @param {Measurements} vector */
const valid = vector => dimensions.every(key => positive(vector?.[key]));

/** @template T @param {Project} project @param {(dir:string, path:string) => T} work */
function locked(project, work) {
  const dir = join(project.stateDir, 'sample-capacity');
  mkdirSync(dir, { recursive: true, mode: 0o700 });
  const lock = join(dir, '.lock');
  try {
    mkdirSync(lock);
  } catch {
    // A crashed writer requires reconciliation. Never steal its lock.
    throw new Error('CAPACITY_BUSY');
  }
  try {
    return work(dir, join(dir, project.name + '.json'));
  } finally {
    rmdirSync(lock);
  }
}

/** @param {Project} project @param {Measurements} measurements */
export function admit(project, measurements) {
  if (!project.capacity) throw new Error('CAPACITY_UNKNOWN');
  const { peak, limit, reserve, startupMs } = project.capacity;
  if (![peak, limit, reserve, measurements].every(valid) || !positive(startupMs)) {
    throw new Error('CAPACITY_UNKNOWN');
  }
  return locked(project, (dir, path) => {
    const held = readdirSync(dir).filter(n => n !== '.lock').map(n => {
      const row = JSON.parse(readFileSync(join(dir, n), 'utf8'));
      if (!valid(row.peak) || n !== row.name + '.json' || row.name === project.name) {
        throw new Error('CAPACITY_CONFLICT');
      }
      return row;
    });
    for (const key of dimensions) {
      const used = held.reduce((sum, row) => sum + row.peak[key], 0);
      // Require room for a second tester even on first launch. Measurements
      // must be free of unrelated workloads. Count every reservation against
      // both bounds, including jobs not yet visible to the host meter.
      const additional = (held.length ? 1 : 2) * peak[key] + reserve[key];
      if (used + additional > limit[key] || used + additional > measurements[key]) {
        throw new Error('CAPACITY_INSUFFICIENT_' + key.toUpperCase());
      }
    }
    const reservation = { name: project.name, peak, limit, reserve, startupMs };
    writeFileSync(path, JSON.stringify(reservation), { flag: 'wx', mode: 0o600, flush: true });
    return reservation;
  });
}

/** @param {Project} project */
export function releaseReservation(project) {
  locked(project, (_, path) => unlinkSync(path));
}
