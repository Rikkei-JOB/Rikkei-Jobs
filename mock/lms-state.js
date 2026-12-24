const fs = require('node:fs');

// Only course registrations and grades survive a redeploy. Never persist SSO tickets.
module.exports = function enrollmentStore(file) {
  const rows = file ? JSON.parse(fs.readFileSync(file, 'utf8')) : [];
  if (!Array.isArray(rows)) throw new Error('Invalid LMS enrollment snapshot');

  function commit(next) {
    if (file) {
      fs.writeFileSync(file + '.tmp', JSON.stringify(next), { mode: 0o600, flush: true });
      fs.renameSync(file + '.tmp', file);
    }
    rows.splice(0, rows.length, ...next);
  }

  return {
    rows,
    insert(row) { commit([...rows, row]); },
    replace(previous, row) { commit(rows.map(item => item === previous ? row : item)); },
    clear() { commit([]); },
  };
};
