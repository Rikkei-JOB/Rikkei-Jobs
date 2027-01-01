import { defineConfig, devices } from "@playwright/test";
const port = process.env.PLAYWRIGHT_PORT ?? "3101";

// Keep browser fixtures independent of a developer's local mock server addresses.
// Explicit environment overrides still take precedence, as in the existing route tests.
process.env.NEXT_PUBLIC_CV_API_PATH ??= "/profile/cvs";

export default defineConfig({
  testDir: "./e2e",
  // Disposable stacks require the dedicated, trace-free sample configuration.
  testIgnore: /sample-(access|shared|runs)\.spec\.ts$/,
  fullyParallel: true,
  forbidOnly: Boolean(process.env.CI),
  retries: process.env.CI ? 1 : 0,
  reporter: "list",
  expect: { timeout: 10_000 },
  use: { baseURL: `http://127.0.0.1:${port}`, trace: "retain-on-failure" },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"], channel: process.env.UT01_BROWSER_CHANNEL } }],
  webServer: {
    env: { PLAYWRIGHT_TEST: "1", NEXT_PUBLIC_PLAYWRIGHT_FIXTURES: "1" },
    command: `npm run dev -- --hostname 127.0.0.1 --port ${port}`,
    url: `http://127.0.0.1:${port}`,
    reuseExistingServer: !process.env.CI,
    timeout: 120_000,
  },
});
