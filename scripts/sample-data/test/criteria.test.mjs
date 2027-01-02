import assert from 'node:assert/strict';
import test from 'node:test';
import { remaining, passingTests } from './support/criteria.mjs';

const safety = [
  'a custom snapshot restores the DB', 'brokenSnapshot', 'lateReference', 'rollback before a SQL stage',
  'missing adapters or barriers', 'retrySameOwner', 'CLI and Actions produce identical plans',
  'conflicts, unmet prerequisites', 'missing evidence or inadequate capacity',
  'seed twice, update, reset and clean keep dry-run counts, immutable anchor and team data',
  'a busy source blocks writes, pg_dump reads while FK and cross-domain writers are blocked',
  'compensation uses committed receipts in reverse order and refuses edits, references or borrowed ownership',
  'a checked SQL inverse restores only a deleted record from its backup inside a transaction',
];

function beforeShared(omit) {
  const report = { criteria: {}, limits: [] };
  remaining({ report, check() {}, node(name, files, required) {
    if (name !== 'safety') return;
    const present = safety.filter(title => title !== omit);
    const tap = [
      ...present.map((title, i) => 'ok ' + (i + 1) + ' - ' + title),
      '# diagnostic - ' + omit,
      '# tests ' + present.length, '# pass ' + present.length, '# skipped 0', '# todo 0',
    ].join('\n');
    passingTests(name, tap, required);
  } });
  return report;
}

for (const title of safety.slice(-4)) test('requires ' + title, () => {
  assert.throws(() => beforeShared(title), /MISSING_TEST/);
});

test('recovery and safety cannot certify repeated seed before shared succeeds', () => {
  const report = beforeShared();
  assert.ok(report.criteria[4]);
  assert.ok(!report.criteria[3]);
});
