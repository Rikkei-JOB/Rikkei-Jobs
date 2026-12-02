import { test, expect } from "@playwright/test";
import { boardFixtures, cors, fixtureJobs, reactJob } from "./candidate-career-fixtures";
import { jobId, cvId } from "./ut01-fixtures";

const jobsListPattern = /\/api\/v1\/public\/jobs(\?.*)?$/;

test.beforeEach(async ({ page }) => {
  await boardFixtures(page);
});

test("loading keeps the search available until job data arrives", async ({ page }) => {
  let release!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  await page.route(jobsListPattern, async route => {
    if (route.request().method() === "OPTIONS") return route.fallback();
    await pending;
    await route.fallback();
  });
  try {
    await page.goto("/candidate/jobs");
    await expect(page.getByRole("status", { name: "Đang tải" })).toBeVisible();
    await expect(page.getByRole("search")).toBeVisible();
    release();
    await expect(page.locator(".jb-list").getByRole("article")).toHaveCount(fixtureJobs.length);
  } finally {
    release();
  }
});

test("search normalizes Vietnamese accents and restores filters through history and refresh", async ({ page }) => {
  await page.goto("/candidate/applications");
  await page.goto("/candidate/jobs");
  const searchBox = page.getByRole("search", { name: "Tìm việc làm" }).getByRole("searchbox", { name: "Từ khoá" });
  const cards = page.locator(".jb-list").getByRole("article");

  await searchBox.fill("lap trinh vien frontend");
  await searchBox.press("Enter");
  await expect(page).toHaveURL(/[?&]q=lap\+trinh\+vien\+frontend/);
  await expect(cards).toHaveCount(1);
  await expect(cards).toContainText(reactJob.title);

  await page.reload();
  await expect(searchBox).toHaveValue("lap trinh vien frontend");
  await expect(cards).toHaveCount(1);
  await expect(cards).toContainText(reactJob.title);

  await page.getByRole("complementary", { name: "Xem nhanh việc làm" }).getByRole("link", { name: reactJob.title }).click();
  await expect(page).toHaveURL(`/candidate/jobs/${jobId}`);
  await page.goBack();
  await expect(page).toHaveURL(/[?&]q=lap\+trinh\+vien\+frontend/);
  await expect(searchBox).toHaveValue("lap trinh vien frontend");
  await expect(cards).toHaveCount(1);

  await page.goBack();
  await expect(page).toHaveURL(/\/candidate\/applications$/);
  await page.goForward();
  await expect(page).toHaveURL(/[?&]q=lap\+trinh\+vien\+frontend/);
  await expect(searchBox).toHaveValue("lap trinh vien frontend");
  await expect(cards).toHaveCount(1);

  await page.getByRole("button", { name: "Xoá bộ lọc", exact: true }).click();
  await expect(page).toHaveURL(/\/candidate\/jobs$/);
  await expect(searchBox).toHaveValue("");
  await expect(cards).toHaveCount(fixtureJobs.length);
});

test("opens job detail and submits the chosen CV", async ({ page }) => {
  await page.goto(`/candidate/jobs/${jobId}`);
  await expect(page.getByRole("heading", { level: 1, name: reactJob.title })).toBeVisible();
  const trigger = page.getByRole("button", { name: "Ứng tuyển", exact: true });
  await trigger.click();
  await expect(page.getByRole("dialog")).toContainText(reactJob.title);
  await page.keyboard.press("Escape");
  await expect(trigger).toBeFocused();
  await trigger.click();
  await page.getByRole("radio", { name: "CV Backend", exact: true }).check();
  await page.getByLabel("Thư giới thiệu", { exact: true }).fill("Mong được đồng hành cùng đội ngũ.");
  const request = page.waitForRequest(r => r.method() === "POST" && r.url().endsWith(`/jobs/${jobId}/apply`));
  await page.getByRole("button", { name: "Gửi ứng tuyển", exact: true }).click();
  expect((await request).postDataJSON()).toEqual({ cvId, coverLetter: "Mong được đồng hành cùng đội ngũ." });
  await expect(page).toHaveURL(/\/candidate\/applications\/20000000/, { timeout: 15_000 });
});

test("quick preview applies without leaving the list", async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 720 });
  await page.goto("/candidate/jobs");
  const firstJob = fixtureJobs[0];
  await page.locator(".jb-list").getByRole("article").first().getByRole("link", { name: firstJob.title }).click();
  await expect(page).toHaveURL(`/candidate/jobs?job=${firstJob.id}`);
  const preview = page.getByRole("complementary", { name: "Xem nhanh việc làm" });
  await expect(preview.getByRole("heading", { level: 2, name: firstJob.title })).toBeVisible();
  await preview.getByRole("button", { name: "Ứng tuyển", exact: true }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog).toBeVisible();
  await expect(dialog).toContainText(firstJob.title);
  await expect(page).toHaveURL(`/candidate/jobs?job=${firstJob.id}`);
});

// Đã bỏ test "closed job explains why applying is unavailable" vì API công khai không trả JD hết hạn.

test("list error can be retried without losing the search form", async ({ page }) => {
  let failed = true;
  await page.route(jobsListPattern, route => {
    if (route.request().method() === "OPTIONS") return route.fallback();
    return failed
      ? route.fulfill({ status: 503, headers: cors, json: { code: "UNAVAILABLE", message: "Chưa thể tải việc làm." } })
      : route.fallback();
  });
  await page.goto("/candidate/jobs?q=React");
  await expect(page.getByRole("alert").filter({ hasText: "Chưa thể tải việc làm." })).toBeVisible();
  const retryButton = page.getByRole("button", { name: "Thử lại", exact: true });
  await expect(retryButton).toBeVisible();
  await expect(page.getByRole("search", { name: "Tìm việc làm" }).getByRole("searchbox", { name: "Từ khoá" })).toHaveValue("React");
  failed = false;
  await retryButton.click();
  const cards = page.locator(".jb-list").getByRole("article");
  await expect(cards).toHaveCount(1);
  await expect(cards).toContainText(reactJob.title);
});

test("mobile detail action and application popup fit a narrow and short screen", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 640 });
  await page.goto(`/candidate/jobs/${jobId}`);
  await expect(page.getByRole("heading", { level: 1, name: reactJob.title })).toBeVisible();
  const trigger = page.locator(".jb-mobile-apply").getByRole("button", { name: "Ứng tuyển", exact: true });
  await trigger.scrollIntoViewIfNeeded();
  await expect(trigger).toBeInViewport();
  await trigger.click();
  const dialog = page.getByRole("dialog");
  await expect(dialog).toBeVisible();
  await page.getByLabel("Thư giới thiệu", { exact: true }).fill("Ứng tuyển từ điện thoại.");
  await page.getByRole("button", { name: "Gửi ứng tuyển", exact: true }).scrollIntoViewIfNeeded();
  const box = await dialog.boundingBox();
  expect(box!.x).toBeGreaterThanOrEqual(0);
  expect(box!.x + box!.width).toBeLessThanOrEqual(360);
  expect(box!.height).toBeLessThanOrEqual(640);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.keyboard.press("Escape");
  await expect(dialog).toBeHidden();
  await expect(trigger).toBeFocused();
});

test("CV loading can be retried while preserving the introduction", async ({ page }) => {
  let failed = true;
  await page.route("**/profile/cvs", route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    return failed
      ? route.fulfill({ status: 503, headers: cors, json: { code: "UNAVAILABLE", message: "Chưa thể tải CV." } })
      : route.fallback();
  });
  await page.goto(`/candidate/jobs/${jobId}`);
  await expect(page.getByRole("heading", { level: 1, name: reactJob.title })).toBeVisible();
  await page.getByRole("button", { name: "Ứng tuyển", exact: true }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog.getByRole("alert")).toContainText("Chưa thể tải CV.");
  await page.getByLabel("Thư giới thiệu", { exact: true }).fill("Giữ lại phần giới thiệu này.");
  await expect(dialog.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeDisabled();
  failed = false;
  await page.getByRole("button", { name: "Tải lại CV", exact: true }).click();
  await page.getByRole("radio", { name: "CV Backend", exact: true }).check();
  await expect(page.getByLabel("Thư giới thiệu", { exact: true })).toHaveValue("Giữ lại phần giới thiệu này.");
  await expect(dialog.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeEnabled();
});

test("reopening refreshes CVs before allowing submission with a new selection", async ({ page }) => {
  let reads = 0, release!: () => void, started!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  const refreshing = new Promise<void>(resolve => { started = resolve; });
  await page.route("**/profile/cvs", async route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    if (++reads === 1) return route.fallback();
    started(); await pending;
    await route.fulfill({ headers: cors, json: [{ id: "40000000-0000-0000-0000-000000000002", name: "CV mới", targetPosition: "React Developer" }] });
  });
  try {
    await page.goto(`/candidate/jobs/${jobId}`);
    await expect(page.getByRole("heading", { level: 1, name: reactJob.title })).toBeVisible();
    const trigger = page.getByRole("button", { name: "Ứng tuyển", exact: true });
    await trigger.click();
    await page.getByRole("radio", { name: "CV Backend", exact: true }).check();
    await page.keyboard.press("Escape");
    await trigger.click();
    await refreshing;
    const send = page.getByRole("button", { name: "Gửi ứng tuyển", exact: true });
    await expect(send).toBeDisabled();
    release();
    await expect(page.getByRole("radio", { checked: true })).toHaveCount(0);
    await expect(send).toBeDisabled();
    await page.getByRole("radio", { name: "CV mới", exact: true }).check();
    await expect(send).toBeEnabled();
  } finally { release(); }
});

test("uncertain submission blocks resending until the result is reconciled", async ({ page }) => {
  let attempts = 0;
  await page.route(`**/recruitment/jobs/${jobId}/apply`, route => { attempts++; return route.abort("failed"); });
  await page.goto(`/candidate/jobs/${jobId}`);
  await expect(page.getByRole("heading", { level: 1, name: reactJob.title })).toBeVisible();
  await page.getByRole("button", { name: "Ứng tuyển", exact: true }).click();
  await page.getByRole("radio", { name: "CV Backend", exact: true }).check();
  await page.getByLabel("Thư giới thiệu", { exact: true }).fill("Giữ nguyên khi chưa rõ kết quả.");
  await page.getByRole("button", { name: "Gửi ứng tuyển", exact: true }).click();
  await expect(page.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeDisabled();
  await expect(page.getByLabel("Thư giới thiệu", { exact: true })).toHaveValue("Giữ nguyên khi chưa rõ kết quả.");
  await page.getByRole("button", { name: "Kiểm tra kết quả", exact: true }).click();
  await expect(page).toHaveURL(/\/candidate\/applications\/20000000/, { timeout: 15_000 });
  expect(attempts).toBe(1);
});
