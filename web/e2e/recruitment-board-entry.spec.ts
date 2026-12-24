import { test, expect, type Page } from "@playwright/test";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

const jobId = "50000000-0000-0000-0000-000000000002";
const applicationId = "20000000-0000-0000-0000-000000000002";
const base = `/hr/recruitment/jobs/${jobId}`;
const statuses = ["SUBMITTED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"];
const job = { id: jobId, title: "Java Developer", companyId: "company", companyName: "Rikkei", status: "APPROVED", requiredSkillCount: 2, updatedAt: "2026-11-20T00:00:00Z", deadline: null };
async function fixture(page: Page) {
  const reads: URL[] = [];
  await page.addInitScript(() => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "entry-token", user: { id: "hr", role: "HR", fullName: "HR A", companyId: "company", mustChangePassword: false } }, version: 0 })));
  await page.route("**/api/v1/**", async route => {
    const url = new URL(route.request().url()), path = url.pathname;
    reads.push(url);
    const reply = (json: unknown) => route.fulfill({ json, headers: { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,OPTIONS" } });
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type" } });
    if (path.endsWith("/auth/me")) return reply({ id: "hr", role: "HR", companyId: "company" });
    if (path.endsWith(`/jobs/${jobId}`)) return reply(job);
    if (path.endsWith("/companies/me/jobs/summary")) return reply({ total: 1, byStatus: { APPROVED: 1 }, expiringSoon: 0 });
    if (path.endsWith("/companies/me/jobs")) return reply({ items: [job], total: 1, page: 1, size: 20 });
    if (path.endsWith("/companies/me")) return reply({ id: "company", name: "Rikkei", status: "VERIFIED" });
    if (path.endsWith("/board")) return reply({ jobId, jobTitle: job.title, companyId: "company", companyName: "Rikkei", readOnly: false, withdrawnCount: 1, matchDataAvailable: true, columns: [...statuses, ...(url.searchParams.get("status") === "WITHDRAWN" ? ["WITHDRAWN"] : [])].map(status => ({ status, count: status === "SCREENING" ? 1 : 0, hasMore: false, nextCursor: null, items: status === "SCREENING" ? [{ applicationId, candidateName: "Nguyễn An", matchScore: 80, matchStale: false, appliedAt: "2026-11-20T00:00:00Z" }] : [] })) });
    if (path.endsWith(`/applications/${applicationId}`)) return reply({ id: applicationId, jobId, jobTitle: job.title, companyName: "Rikkei", status: "SCREENING", candidate: { fullName: "Nguyễn An", userId: "candidate" }, createdAt: "2026-11-20T00:00:00Z", rounds: [], roundRevisions: [], history: [], allowedTransitions: [] });
    if (path.endsWith("/applications")) return reply({ items: [{ id: applicationId, jobId, jobTitle: job.title, candidateName: "Nguyễn An", status: "SCREENING", createdAt: "2026-11-20T00:00:00Z" }], total: 1, page: Number(url.searchParams.get("page") || 1), size: 20 });
    return reply({ items: [], total: 0 });
  });
  return reads;
}

test("job entry opens its applications and no longer links to board", async ({ page }) => {
  await fixture(page);
  await page.goto("/hr/jobs");
  const entry = page.getByRole("link", { name: "Xem hồ sơ ứng tuyển: Java Developer" });
  await expect(entry).toHaveAttribute("href", base);
  await expect(page.getByRole("link", { name: /Bảng tuyển dụng:/ })).toHaveCount(0);
  await entry.click();
  await expect(page.getByRole("tab", { name: "Danh sách", exact: true })).toHaveAttribute("aria-selected", "true");
  await expect(page.getByRole("tab", { name: "Bảng tuyển dụng", exact: true })).toBeVisible();
});

test("mode switching preserves JD, common filters, list page and browser history", async ({ page }) => {
  const reads = await fixture(page);
  await page.goto(`${base}?q=An&status=SCREENING&page=2&jdStatus=APPROVED&jdQ=Java`);
  await expect(page.getByRole("link", { name: "Xem hồ sơ Nguyễn An" }).first()).toBeVisible();
  await page.getByRole("tab", { name: "Bảng tuyển dụng", exact: true }).click();
  await expect(page.getByRole("region", { name: "Bảng tuyển dụng", exact: true })).toBeVisible();
  await expect(page.getByRole("heading", { level: 1 })).toHaveCount(1);
  await expect(page.getByRole("searchbox", { name: "Tìm kiếm ứng viên" })).toHaveValue("An");
  await expect(page.locator("[data-board-column]")).toHaveCount(1);
  await expect(page.locator('[data-board-column="SCREENING"]')).toBeVisible();
  expect(reads.some(url => url.pathname.endsWith("/board") && url.searchParams.get("q") === "An" && url.searchParams.get("status") === "SCREENING")).toBe(true);
  await page.getByRole("tab", { name: "Danh sách", exact: true }).click();
  await expect(page.getByRole("tab", { name: "Danh sách", exact: true })).toHaveAttribute("aria-selected", "true");
  await expect(page).not.toHaveURL(/view=board/);
  await expect(page).toHaveURL(/page=2/);
  await expect(page.getByRole("link", { name: "Danh sách JD", exact: true })).toHaveAttribute("href", "/hr/recruitment?status=APPROVED&q=Java");
  await page.goBack();
  await expect(page.getByRole("tab", { name: "Bảng tuyển dụng", exact: true })).toHaveAttribute("aria-selected", "true");
  await page.reload();
  await expect(page.getByRole("region", { name: "Bảng tuyển dụng", exact: true })).toBeVisible();
});

test("detail return keeps mode and board-specific filters", async ({ page }) => {
  await fixture(page);
  await page.goto(`${base}?view=board&q=An&minScore=50&matchState=AVAILABLE`);
  await page.getByRole("tab", { name: "Danh sách", exact: true }).click();
  await page.getByRole("link", { name: "Xem hồ sơ Nguyễn An" }).first().click();
  await expect(page.getByRole("link", { name: "Mở trong bảng tuyển dụng", exact: true })).toHaveAttribute("href", new RegExp(`^${base}\\?.*minScore=50.*applicationId=${applicationId}`));
  await page.getByRole("link", { name: "Danh sách đơn ứng tuyển", exact: true }).click();
  await expect(page).toHaveURL(/minScore=50/);
  await expect(page).toHaveURL(/matchState=AVAILABLE/);
  await page.getByRole("tab", { name: "Bảng tuyển dụng", exact: true }).click();
  await expect(page.getByLabel("Điểm từ")).toHaveValue("50");
});

test("board score form preserves common filters and clearing resets board filters", async ({ page }) => {
  await fixture(page);
  await page.goto(`${base}?view=board&q=An&status=SCREENING`);
  await page.getByLabel("Điểm từ", { exact: true }).fill("50");
  await page.getByRole("button", { name: "Áp dụng bộ lọc", exact: true }).click();
  await expect(page).toHaveURL(/minScore=50/);
  await expect(page.getByRole("searchbox", { name: "Tìm kiếm ứng viên" })).toHaveValue("An");
  await expect(page).toHaveURL(/status=SCREENING/);
  await page.getByRole("button", { name: "Xoá bộ lọc", exact: true }).click();
  await expect(page).not.toHaveURL(/minScore|status=|q=/);
  await expect(page.locator("[data-board-column]")).toHaveCount(6);
});

for (const [name, width, height] of [["desktop", 1440, 1000], ["tablet", 834, 1112], ["mobile", 390, 844], ["narrow", 360, 844]] as const) {
  test(`application board fits ${name}`, async ({ page }) => {
    await fixture(page);
    await page.setViewportSize({ width, height });
    await page.goto(`${base}?view=board`);
    await expect(page.getByRole("region", { name: "Bảng tuyển dụng", exact: true })).toBeVisible();
    await expect(page.getByRole("tab", { name: "Bảng tuyển dụng", exact: true })).toHaveAttribute("aria-selected", "true");
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    const dir = resolve(__dirname, "../../docs/design/recruitment-board-entry");
    mkdirSync(dir, { recursive: true });
    await page.screenshot({ path: resolve(dir, `${name}.png`), fullPage: true });
  });
}
