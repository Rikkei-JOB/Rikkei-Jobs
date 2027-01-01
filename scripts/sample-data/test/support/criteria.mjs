import assert from 'node:assert/strict';

export function passingTests(name, text, required) {
  const total = Number(/^# tests (\d+)/m.exec(text)?.[1]);
  const passed = [...text.matchAll(/^\s*ok \d+ - (.+)$/gm)].map(match => match[1]);
  if (!total || !/^# skipped 0\s*$/m.test(text) || !/^# todo 0\s*$/m.test(text) ||
      Number(/^# pass (\d+)/m.exec(text)?.[1]) !== total ||
      required.some(prefix => !passed.some(title => title.startsWith(prefix)))) {
    throw new Error(name + '_MISSING_TEST');
  }
  return total;
}

export function remaining({ report, node, check, tests }) {
  report.limits.push('The shared control uses the demo group with report dependencies online. Runs use 96 MiB heaps and staggered starts alongside it.',
    'Capacity is measured separately with two simultaneous private projects before routing.',
    'Recovery and out-of-order group checks use compact or small PostgreSQL fixtures.');
  node('independent', ['live/acceptance'], ['independentOffers'], (text, data) => {
    data.sharedApplications = Number(/INDEPENDENT_PASSED (\d+)/.exec(text)?.[1]);
    assert.ok(data.sharedApplications > 1);
    data.routed = JSON.parse(/INDEPENDENT_PASSED \d+ (\[[^\n]+\])/.exec(text)[1]);
  });
  report.criteria[6] = 'independent';
  node('safety', ['backup','lifecycle','runs','dispatch','request','project'], [
    'a custom snapshot restores the DB', 'brokenSnapshot', 'lateReference', 'rollback before a SQL stage',
    'missing adapters or barriers', 'retrySameOwner', 'CLI and Actions produce identical plans',
    'conflicts, unmet prerequisites', 'missing evidence or inadequate capacity',
    'seed twice, update, reset and clean keep dry-run counts, immutable anchor and team data',
    'a busy source blocks writes, pg_dump reads while FK and cross-domain writers are blocked',
    'compensation uses committed receipts in reverse order and refuses edits, references or borrowed ownership',
    'a checked SQL inverse restores only a deleted record from its backup inside a transaction',
  ]);
  const bash = process.env.SAMPLE_TEST_BASH ?? 'bash';
  check('workflow', bash, [tests + 'workflow.test.sh'], text => assert.match(text, /workflow checks passed/));
  check('host', bash, [tests + 'host.test.sh'], text => {
    assert.match(text, /pass 5\b/);
    assert.match(text, /skipped 0\b/);
  });
  node('capacity', ['live/capacity'], ['two isolated projects'], (text, data) => {
    const metrics = JSON.parse(/CAPACITY_METRICS (\{[^\n]+\})/.exec(text)?.[1] ?? '{}');
    assert.equal(Object.keys(metrics.times).length, 2);
    assert.equal(Object.keys(metrics.peaks).length, 6);
    for (const { startup, seed, verified } of Object.values(metrics.times)) {
      assert.ok(startup > 0 && seed > startup && verified > seed);
    }
    Object.assign(data, metrics);
  });
  report.criteria[5] = 'safety, workflow, host, capacity';
  check('access', process.execPath, ['node_modules/@playwright/test/cli.js', 'test',
    '--config=playwright.samples.config.ts', 'e2e/sample-access.spec.ts'], text => {
    assert.match(text, /\b1 passed\b/);
    assert.doesNotMatch(text, /\d+ skipped/);
  }, new URL('../../../../web/', import.meta.url));
  node('recovery', ['live/shared'], ['recover interrupted stages'], undefined, ['--test-name-pattern=^recover interrupted stages']);
  report.criteria[4] = 'recovery, safety, independent';
}
