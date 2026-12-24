// NT-08: chụp nút "Xuất Excel" ở màn tìm ứng viên trên stack dev thật và lưu file .xlsx tải về.
//
//   cd web && node ../scripts/nt08/capture.mjs ../docs/api/screenshots/NT-08
//
// Cần backend (gateway :8080), seed NT-16 và frontend dev ở http://localhost:3000.
import { createHash } from "node:crypto";
import { mkdir } from "node:fs/promises";
import { join, resolve } from "node:path";
import { createRequire } from "node:module";

const require = createRequire(resolve("package.json"));
const { chromium } = require("@playwright/test");
const out = resolve(process.argv[2] ?? "nt08-screenshots");
const web = process.env.NT08_WEB ?? "http://localhost:3000";
const api = process.env.NT08_API ?? "http://localhost:8080/api/v1";
const hex = createHash("md5").update("nt16-job-1").digest("hex");
const jobId = `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;

await mkdir(out, { recursive: true });
const session = await (await fetch(`${api}/auth/login`, {
  method: "POST", headers: { "Content-Type": "application/json" },
  body: JSON.stringify({ email: "hr1@rikkeijobs.test", password: "Test@123" }),
})).json();

const browser = await chromium.launch({ channel: process.env.NT08_BROWSER ?? "chrome" });
const context = await browser.newContext({ viewport: { width: 1280, height: 900 }, acceptDownloads: true });
const page = await context.newPage();
await page.addInitScript((value) => localStorage.setItem("rikkei-jobs-auth",
  JSON.stringify({ state: { token: value.accessToken, user: value.user }, version: 0 })), session);
const hide = "nextjs-portal { display: none !important; }";

await page.goto(`${web}/hr/jobs/${jobId}/candidates`);
await page.getByTestId("candidate-name").first().waitFor({ timeout: 60_000 });
await page.waitForLoadState("networkidle");
await page.screenshot({ path: join(out, "export-button.png"), style: hide });

const [download] = await Promise.all([
  page.waitForEvent("download", { timeout: 60_000 }),
  page.getByTestId("export-excel").click(),
]);
const file = join(out, download.suggestedFilename());
await download.saveAs(file);
await page.getByRole("status").filter({ hasText: "Đã xuất" }).waitFor({ timeout: 30_000 });
await page.screenshot({ path: join(out, "export-done.png"), style: hide });

// Ứng viên chưa mở liên hệ: bấm "Xem liên hệ" trên thẻ đầu tiên (nếu có nút) để chụp trạng thái khoá.
const contactButton = page.getByRole("button", { name: /liên hệ/i }).first();
if (await contactButton.count()) {
  await contactButton.click();
  const dialog = page.getByRole("dialog");
  await dialog.waitFor({ timeout: 15_000 });
  await dialog.getByText(/Đang kiểm tra quyền/).waitFor({ state: "hidden", timeout: 60_000 });
  await page.waitForLoadState("networkidle");
  await page.screenshot({ path: join(out, "contact-locked.png"), style: hide });
}

console.log(`Đã lưu ảnh và ${file}`);
await browser.close();
