import { test, expect, type Page } from "@playwright/test";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";
import { chooseOption } from "./select-menu";
const a = "50000000-0000-0000-0000-000000000001", b = "50000000-0000-0000-0000-000000000002";
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,OPTIONS" };
async function fixtures(page: Page, statsFail = false) {
  const user = { id: "hr-jd", role: "HR", fullName: "HR", companyId: "company", mustChangePassword: false };
  await page.addInitScript(user => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })), user);
  await page.route("**/api/v1/**", async route => {
    const url = new URL(route.request().url()), path = url.pathname;
    const json = (data: unknown, status = 200) => route.fulfill({ headers: cors, json: data, status });
    if (route.request().method() === "OPTIONS") return route.fulfill({ headers: cors, status: 204 });
    if (path.endsWith("/auth/me")) return json(user);
    if (path.endsWith("/companies/me/jobs/application-stats")) return json({ items: [{ jobId: a, totalApplications: 21, counts: {}, invitedCount: 0, appliedFromInviteCount: 0 }, { jobId: b, totalApplications: 0, counts: {}, invitedCount: 0, appliedFromInviteCount: 0 }] }, statsFail ? 503 : 200);
    if (path.endsWith("/companies/me/jobs/summary")) return json({ total: 2, byStatus: { DRAFT: 0, PENDING: 0, APPROVED: 1, REJECTED: 0, CLOSED: 1 }, expiringSoon: 0 });
    if (path.endsWith("/companies/me/jobs")) return json({ items: [{ id: a, title: "Java Developer", status: "APPROVED" }, { id: b, title: "Frontend Developer", status: "CLOSED" }].filter(job => !url.searchParams.get("status") || job.status === url.searchParams.get("status")), total: url.searchParams.get("status") ? 1 : 2, page: 1, size: 20 });
    if (path.endsWith(`/jobs/${a}`)) return json({ id: a, title: "Java Developer", companyId: "company" });
    if (path.endsWith(`/jobs/${b}`)) return json({ id: b, title: "Frontend Developer", companyId: "company" });
    if (/\/jobs\//.test(path)) return json({ message: "Không tìm thấy JD." }, 404);
    if (path.endsWith("/hr/applications")) {
      const jobId = url.searchParams.get("jobId"), current = Number(url.searchParams.get("page") || 1);
      return json({ items: jobId === a ? [{ id: "app-a", candidateName: "Nguyễn Văn An", jobId: a, jobTitle: "Java Developer", status: "INTERVIEW", createdAt: "2026-12-01T00:00:00Z" }] : [], total: jobId === a ? 21 : 0, page: current, size: 20 });
    }
    if (path.endsWith("/applications/app-a")) return json({ id: "app-a", jobId: a, jobTitle: "Java Developer", companyId: "company", companyName: "Rikkei", candidate: { userId: "candidate", fullName: "Nguyễn Văn An" }, status: "INTERVIEW", rounds: [], roundRevisions: [], history: [], allowedTransitions: [], matchStatus: "UNAVAILABLE", match: null, createdAt: "2026-12-01T00:00:00Z", offer: null });
    return json({ items: [], total: 0 });
  });
}
test("JD list opens scoped candidates and restores filters after viewing an application", async ({ page }) => {
  await fixtures(page); await page.goto("/hr/recruitment?status=APPROVED");
  await expect(page.getByRole("link", { name: /Java Developer/ })).toBeVisible();
  await expect(page.getByText("Nguyễn Văn An")).toHaveCount(0);
  await page.getByRole("link", { name: /Java Developer/ }).click();
  await expect(page).toHaveURL(new RegExp(`/jobs/${a}`));
  await chooseOption(page.locator("#hr-status-filter"), "INTERVIEW");
  await page.getByRole("button", { name: "Sau", exact: true }).click();
  await expect(page).toHaveURL(/page=2/);
  const listUrl = page.url();
  await page.getByRole("link", { name: "Xem hồ sơ Nguyễn Văn An" }).first().click();
  await expect(page.getByRole("heading", { name: "Nguyễn Văn An" })).toBeVisible();
  await page.getByRole("link", { name: "Danh sách đơn ứng tuyển" }).click();
  await expect(page).toHaveURL(listUrl);
  await page.getByRole("link", { name: "Danh sách JD" }).click();
  await expect(page).toHaveURL(/\/hr\/recruitment\?status=APPROVED$/);
});
test("closed and empty JDs are visible and empty differs from missing JD", async ({ page }) => {
  await fixtures(page); await page.goto("/hr/recruitment");
  await page.getByRole("link", { name: /Frontend Developer/ }).click();
  await expect(page.getByText("Chưa có hồ sơ phù hợp")).toBeVisible();
  await page.goto("/hr/recruitment/jobs/50000000-0000-0000-0000-000000000099");
  await expect(page.getByRole("alert").filter({ hasText: "Không tìm thấy JD." })).toBeVisible();
  await expect(page.getByText("Chưa có hồ sơ phù hợp")).toHaveCount(0);
});
test("statistics failure does not pretend zero and legacy links keep candidate filters", async ({ page }) => {
  await fixtures(page, true); await page.goto("/hr/recruitment");
  await expect(page.getByText("Chưa tải được số hồ sơ.")).toBeVisible();
  await page.goto(`/hr/recruitment?jobId=${a}&status=INTERVIEW&page=2`);
  await expect(page).toHaveURL(new RegExp(`/jobs/${a}\\?status=INTERVIEW&page=2`));
  await expect(page.getByText("Nguyễn Văn An").first()).toBeVisible();
});

test("foreign-company JD is not rendered as an empty JD", async ({ page }) => {
  await fixtures(page);
  await page.route(`**/api/v1/jobs/${a}`, route => route.fulfill({ headers: cors, json: { id: a, title: "Private JD", companyId: "other-company" } }));
  await page.goto(`/hr/recruitment/jobs/${a}`);
  await expect(page.getByRole("alert").filter({ hasText: "Không tìm thấy JD." })).toBeVisible();
  await expect(page.getByText("Private JD")).toHaveCount(0);
  await expect(page.getByText("Nguyễn Văn An")).toHaveCount(0);
});
test("late candidate request for previous JD cannot replace the next JD", async ({ page }) => {
  await fixtures(page);
  let started = false;
  await page.route("**/api/v1/recruitment/hr/applications?**", async route => {
    if (new URL(route.request().url()).searchParams.get("jobId") === a) {
      started = true; await new Promise(resolve => setTimeout(resolve, 800));
    }
    await route.fallback();
  });
  await page.goto(`/hr/recruitment/jobs/${a}`);
  await expect.poll(() => started).toBe(true);
  await page.goto(`/hr/recruitment/jobs/${b}`);
  await expect(page.getByRole("heading", { name: "Frontend Developer" })).toBeVisible();
  await expect(page.getByText("Chưa có hồ sơ phù hợp")).toBeVisible();
  await expect(page.getByText("Nguyễn Văn An")).toHaveCount(0);
});

test("returning from job management refreshes JD titles", async ({ page }) => {
  await fixtures(page);
  let title = "Java Developer";
  await page.route("**/api/v1/companies/me/jobs?**", route => route.fulfill({ headers: cors, json: { items: [{ id: a, title, status: "APPROVED" }], total: 1, size: 20, page: 1 } }));
  await page.goto("/hr/recruitment");
  await expect(page.getByRole("link", { name: /Java Developer/ })).toBeVisible();
  await page.getByRole("navigation", { name: "Menu HR", exact: true }).getByRole("link", { name: "Tin tuyển dụng", exact: true }).click();
  await expect(page).toHaveURL(/\/hr\/jobs$/);
  title = "Java Developer Updated";
  await page.getByRole("navigation", { name: "Menu HR", exact: true }).getByRole("link", { name: "Hồ sơ ứng tuyển", exact: true }).click();
  await expect(page.getByRole("link", { name: /Java Developer Updated/ })).toBeVisible();
});

for (const [label, width, height] of [["desktop", 1440, 1000], ["tablet", 768, 1024], ["mobile", 360, 780]] as const) {
  test(`JD pages fit ${label}`, async ({ page }) => {
    await fixtures(page); await page.setViewportSize({ width, height });
    const dir = resolve(__dirname, "../../docs/design/jd-applications"); mkdirSync(dir, { recursive: true });
    for (const [name, path, heading] of [["jobs", "/hr/recruitment", "Hồ sơ ứng tuyển"], ["candidates", `/hr/recruitment/jobs/${a}`, "Java Developer"], ["empty", `/hr/recruitment/jobs/${b}`, "Frontend Developer"]]) {
      await page.goto(path);
      await expect(page.getByRole("heading", { name: heading, exact: true })).toBeVisible();
      if (name === "jobs") await expect(page.getByRole("link", { name: /Java Developer/ })).toBeVisible();
      else if (name === "candidates") await expect(page.getByRole("link", { name: "Xem hồ sơ Nguyễn Văn An" }).first()).toBeVisible();
      else await expect(page.getByText("Chưa có hồ sơ phù hợp")).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      await page.screenshot({ path: resolve(dir, `${name}-${label}.png`), fullPage: true });
    }
  });
}

test("searches JD and candidate names and preserves search across detail navigation", async ({ page }) => {
  await fixtures(page);
  await page.goto("/hr/recruitment?status=APPROVED&page=2");
  await page.getByRole("searchbox", { name: "Tìm kiếm JD" }).fill("Java");
  await Promise.all([
    page.waitForRequest(req => req.url().includes("/companies/me/jobs?") && new URL(req.url()).searchParams.get("q") === "Java"),
    page.getByRole("button", { name: "Tìm kiếm", exact: true }).click(),
  ]);
  await expect(page).toHaveURL(/status=APPROVED&q=Java$/);
  await page.getByRole("link", { name: /Java Developer/ }).click();
  await expect(page).toHaveURL(/jdQ=Java/);
  await page.getByRole("searchbox", { name: "Tìm kiếm ứng viên" }).fill("Nguyễn");
  await Promise.all([
    page.waitForRequest(req => req.url().includes("/hr/applications?") && new URL(req.url()).searchParams.get("q") === "Nguyễn"),
    page.getByRole("button", { name: "Tìm kiếm", exact: true }).click(),
  ]);
  await expect(page.getByRole("searchbox", { name: "Tìm kiếm ứng viên" })).toHaveValue("Nguyễn");
  const listUrl = page.url();
  await page.getByRole("link", { name: "Xem hồ sơ Nguyễn Văn An" }).first().click();
  await page.getByRole("link", { name: "Danh sách đơn ứng tuyển" }).click();
  await expect(page).toHaveURL(listUrl);
  await page.getByRole("link", { name: "Danh sách JD" }).click();
  await expect(page.getByRole("searchbox", { name: "Tìm kiếm JD" })).toHaveValue("Java");
  await page.getByRole("searchbox", { name: "Tìm kiếm JD" }).fill("");
  await page.getByRole("button", { name: "Tìm kiếm", exact: true }).click();
  await expect(page).toHaveURL(/status=APPROVED$/);
});
