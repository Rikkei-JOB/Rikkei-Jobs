const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');

function prepare(file, data) {
  fs.writeFileSync(file + '.tmp', JSON.stringify(data), { mode: 0o600, flush: true });
}
function atomic(file, data) {
  prepare(file, data);
  fs.renameSync(file + '.tmp', file);
}
const read = file => JSON.parse(fs.readFileSync(file, 'utf8'));
const digest = rows => crypto.createHash('sha256').update(JSON.stringify(rows)).digest('hex');

// Keep the array format used by Campus deployment and backup tooling.
module.exports = function enrollmentStore(file) {
  const rows = file ? read(file) : [];
  if (!Array.isArray(rows)) throw new Error('Invalid LMS enrollment snapshot');
  const directory = file && path.join(path.dirname(file), 'sample-catalog');
  const pointer = directory && path.join(directory, 'active.json');
  const lock = directory && path.join(directory, 'lease.json');
  let lease = lock && fs.existsSync(lock) ? read(lock) : null;
  let version = 'base';

  // If interrupted between renames, only the durable row image may decide
  // which catalog to serve. Unrecognized changes require operator recovery.
  if (pointer && fs.existsSync(pointer)) {
    const active = read(pointer);
    version = active.version;
    if (active.pending) {
      const current = digest(rows);
      if (current === active.pending.after) version = active.pending.version;
      else if (current !== active.pending.before) throw new Error('Campus recovery required');
      atomic(pointer, { version });
    }
  }

  let interrupted = false;
  const frozen = () => interrupted || (lease && lease.expires > Date.now());
  const owns = token => !interrupted && frozen() && token === lease.lease;
  function setLease(next) {
    atomic(lock, next);
    lease = next;
  }
  function commit(next) {
    if (frozen()) throw new Error('Campus frozen');
    if (file) atomic(file, next);
    rows.splice(0, rows.length, ...next);
  }

  function publish(token, target, next) {
    if (!owns(token)) throw new Error('Campus lease expired');
    const before = digest(rows);
    if (before !== digest(read(file))) throw new Error('Campus state changed');
    const after = digest(next);
    if (before !== after) {
      prepare(file, next);
      atomic(pointer, { version, pending: { version: target, before, after } });
      // Fence all further writes until restart if a final rename fails.
      interrupted = true;
      fs.renameSync(file + '.tmp', file);
    }
    atomic(pointer, { version: target });
    interrupted = false;
    version = target;
    rows.length = 0;
    for (const row of next) rows.push(row);
  }

  return {
    rows, directory, frozen, owns, setLease, publish,
    get version() { return version; },
    insert(row) { commit([...rows, row]); },
    replace(previous, row) { commit(rows.map(item => item === previous ? row : item)); },
    clear() { commit([]); },
  };
};
