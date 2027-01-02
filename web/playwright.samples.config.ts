import { execFileSync } from "node:child_process";
import { defineConfig, devices } from "@playwright/test";

const { SAMPLE_BASE_URL: baseURL, SAMPLE_FIXTURE_ID: id } = process.env;
const access = !baseURL && !id;
if (!access) {
  if (!baseURL || !/^http:\/\/127\.0\.0\.1:[1-9]\d{0,4}$/.test(baseURL) || !id || !/^[a-f0-9]{24}$/.test(id)) {
    throw new Error("Run sample browser tests through the disposable live runner");
  }

  // The launcher binds its own random loopback port before creating this gateway.
  // A URL supplied by the shell alone must never select an existing dev server.
  const origin = execFileSync("docker", [
    "ps", "--filter", "label=com.docker.compose.project=jobs-sample-" + id,
    "--filter", "label=com.docker.compose.service=api-gateway",
    "--filter", "label=jobs.sample.fixture=" + id,
    "--format", '{{.Label "jobs.sample.web"}}',
  ], { encoding: "utf8", timeout: 10000, windowsHide: true }).trim();
  if (origin !== baseURL || process.env.NEXT_PUBLIC_PLAYWRIGHT_FIXTURES === "1") {
    throw new Error("Unknown sample stack");
  }
}
export default defineConfig({
  testDir: "./e2e",
  testMatch: access ? /sample-access\.spec\.ts$/ : process.env.SAMPLE_RUNS === "1" ? /sample-runs\.spec\.ts$/ : /sample-shared\.spec\.ts$/,
  forbidOnly: true,
  workers: 1,
  reporter: "list",
  use: {
    ...devices["Desktop Chrome"],
    baseURL: access ? undefined : baseURL,
    trace: "off",
    video: "off",
    screenshot: "off",
  },
});
