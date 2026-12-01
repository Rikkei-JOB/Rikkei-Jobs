// NT-16: chụp màn tìm ứng viên trên stack dev thật và ghi lại request khi gõ vào ô tìm (bằng chứng debounce).
//
//   cd web && node ../scripts/nt16/capture.mjs ../docs/api/screenshots/NT-16
//
// Cần backend (gateway :8080) và frontend dev ở http://localhost:3000 (gateway chỉ cho CORS từ địa chỉ này).
import { createHash } from "node:crypto";
import { mkdir, writeFile } from "node:fs/promises";
import { join, resolve } from "node:path";
import { createRequire } from "node:module";

const require = createRequire(resolve("package.json"));
const { chromium } = require("@playwright/test");
const out = resolve(process.argv[2] ?? "nt16-screenshots");
const web = process.env.NT16_WEB ?? "http://localhost:3000";
const api = process.env.NT16_API ?? "http://localhost:8080/api/v1";
const hex = createHash("md5").update("nt16-job-1").digest("hex");
const jobId = `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;

await mkdir(out, { recursive: true });
const session = await (await fetch(`${api}/auth/login`, {
  method: "POST", headers: { "Content-Type": "application/json" },
  body: JSON.stringify({ email: "hr1@rikkeijobs.test", password: "Test@123" }),
})).json();

const browser = await chromium.launch({ channel: process.env.NT16_BROWSER ?? "chrome" });
const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
await page.addInitScript((value) => localStorage.setItem("rikkei-jobs-auth",
  JSON.stringify({ state: { token: value.accessToken, user: value.user }, version: 0 })), session);
const hide = "nextjs-portal { display: none !important; }";
const requests = [];
page.on("request", (request) => {
  if (request.url().includes(`/jobs/${jobId}/candidates`)) {
    requests.push({ at: Date.now(), url: decodeURIComponent(new URL(request.url()).search) });
  }
});

// Skeleton: giữ request đầu lại 1,5 giây để kịp chụp trạng thái đang tải.
let held = false;
await page.route(`**/jobs/${jobId}/candidates**`, async (route) => {
  if (!held) {
    held = true;
    await new Promise((done) => setTimeout(done, 1500));
  }
  await route.continue();
});
await page.goto(`${web}/hr/jobs/${jobId}/candidates`);
await page.getByTestId("candidate-skeleton").waitFor();
await page.screenshot({ path: join(out, "loading-skeleton.png"), style: hide });
await page.getByTestId("candidate-name").first().waitFor({ timeout: 60_000 });
await page.waitForLoadState("networkidle");
await page.screenshot({ path: join(out, "results.png"), fullPage: true, style: hide });

// Gõ từng phím vào ô tìm, mỗi phím cách 60ms (< 300ms debounce).
const before = requests.length;
const started = Date.now();
await page.getByTestId("candidate-query").pressSequentially("nguyen van", { delay: 60 });
// Chờ kết quả lọc về thật (máy chậm thì request có thể mất vài giây) rồi mới chụp.
await page.getByTestId("candidate-name").first().filter({ hasText: /Nguy[eễ]n V[aă]n/i }).waitFor({ timeout: 60_000 });
await page.waitForLoadState("networkidle");
const typed = requests.slice(before);
await page.screenshot({ path: join(out, "search-by-name.png"), fullPage: true, style: hide });

const lines = [
  "# Request khi gõ \"nguyen van\" vào ô tìm (10 phím, mỗi phím cách 60ms)",
  "",
  `Số request tới /jobs/{id}/candidates sau khi gõ: ${typed.length}`,
  "",
  ...typed.map((r) => `- +${r.at - started} ms: ${r.url}`),
];
await writeFile(join(out, "typing-requests.md"), lines.join("\n") + "\n", "utf8");

await page.setViewportSize({ width: 390, height: 844 });
await page.reload();
await page.getByTestId("candidate-name").first().waitFor({ timeout: 60_000 });
await page.screenshot({ path: join(out, "mobile.png"), style: hide });
await browser.close();
console.log(lines.join("\n"));
