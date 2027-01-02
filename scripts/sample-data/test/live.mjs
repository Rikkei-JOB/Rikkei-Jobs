const suites = process.argv.slice(2);
if (!suites.length || suites.some(name => !/^[a-z][a-z0-9-]*$/.test(name))) {
  throw new Error('LIVE_SUITE_REQUIRED');
}
for (const name of new Set(suites)) await import(`./live/${name}.test.mjs`);
