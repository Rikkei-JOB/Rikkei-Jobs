import { test, expect } from "@playwright/test";
import { boardFixtures, fixtureJobs, reactJob } from "./candidate-career-fixtures";

const tracked = (urls: URL[]) => urls.filter(url => url.searchParams.get("track") === "true");
const javaJob = fixtureJobs.find(job => job.title === "Java Backend Developer")!;

test("opening the detail page records exactly one tracked view with the user token", async ({ page }) => {
  const fixture = await boardFixtures(page);
  const request = page.waitForRequest(
    r => r.method() === "GET" && /\/public\/jobs\/[^/?]+\?/.test(r.url()) && r.url().includes("track=true"),
  );

  await page.goto(`/candidate/jobs/${javaJob.id}`);
  await expect(page.getByRole("heading", { level: 1, name: javaJob.title })).toBeVisible();

  // Request chi tiết đầu tiên phải mang sẵn bearer token sau khi store đăng nhập đã nạp.
  expect((await request).headers()["authorization"]).toMatch(/^Bearer /);
  await expect.poll(() => tracked(fixture.detailRequests).length).toBe(1);

  // Sau khi thẻ điểm khớp tải xong, không được phát sinh thêm request track=true thứ hai.
  await expect(page.getByRole("img", { name: "Điểm phù hợp 62%" })).toBeVisible();
  expect(tracked(fixture.detailRequests).length).toBe(1);
});

test("going back to the page records another view", async ({ page }) => {
  const fixture = await boardFixtures(page);

  await page.goto(`/candidate/jobs/${javaJob.id}`);
  await expect(page.getByRole("heading", { level: 1, name: javaJob.title })).toBeVisible();
  await expect.poll(() => tracked(fixture.detailRequests).length).toBe(1);

  // Rời chi tiết qua đường dẫn điều hướng rồi quay lại bằng nút Back trên trình duyệt.
  await page.getByRole("navigation", { name: "Đường dẫn" }).getByRole("link", { name: "Việc làm", exact: true }).click();
  await expect(page).toHaveURL(/\/candidate\/jobs$/);
  await expect(page.locator(".jb-list").getByRole("article")).toHaveCount(3);

  await page.goBack();
  await expect(page.getByRole("heading", { level: 1, name: javaJob.title })).toBeVisible();
  await expect.poll(() => tracked(fixture.detailRequests).length).toBe(2);
});

test("quick preview and hover never record a view", async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 720 });
  const fixture = await boardFixtures(page);

  await page.goto("/candidate/jobs");
  const cards = page.locator(".jb-list").getByRole("article");
  await expect(cards).toHaveCount(3);

  const preview = page.getByRole("complementary", { name: "Xem nhanh việc làm" });
  await expect(preview.getByRole("heading", { level: 2, name: fixtureJobs[0].title })).toBeVisible();

  // Rê chuột tải trước thẻ thứ hai và bấm xem nhanh thẻ thứ ba ở màn hình rộng.
  await cards.nth(1).getByRole("link", { name: fixtureJobs[1].title }).hover();
  await cards.nth(2).getByRole("link", { name: fixtureJobs[2].title }).click();
  await expect(preview.getByRole("heading", { level: 2, name: fixtureJobs[2].title })).toBeVisible();

  expect(fixture.detailRequests.length).toBeGreaterThanOrEqual(1);
  expect(tracked(fixture.detailRequests).length).toBe(0);
});

test("guest sees a login prompt and no match request", async ({ page }) => {
  const fixture = await boardFixtures(page, { signedIn: false });
  const detailRequest = page.waitForRequest(
    r => r.method() === "GET" && /\/public\/jobs\/[^/?]+\?/.test(r.url()) && r.url().includes("track=true"),
  );

  await page.goto("/jobs/" + javaJob.id);
  await expect(page.getByRole("heading", { level: 1, name: javaJob.title })).toBeVisible();

  const fitPanel = page.getByRole("region", { name: "Mức phù hợp" });
  await expect(fitPanel).toContainText("Đăng nhập để xem mức phù hợp");
  await expect(fitPanel.getByRole("link", { name: "Đăng nhập", exact: true })).toHaveAttribute("href", "/login");

  expect(fixture.matchRequests.length).toBe(0);
  await expect.poll(() => tracked(fixture.detailRequests).length).toBe(1);
  expect((await detailRequest).headers()["authorization"]).toBeUndefined();
});

test("candidate sees the match card on the detail page and in the quick preview", async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 720 });
  const fixture = await boardFixtures(page);

  await page.goto(`/candidate/jobs/${javaJob.id}`);
  await expect(page.getByRole("heading", { level: 1, name: javaJob.title })).toBeVisible();
  await expect(page.getByRole("img", { name: "Điểm phù hợp 62%" })).toBeVisible();

  const fitPanel = page.getByRole("region", { name: "Mức phù hợp" });
  await expect(
    fitPanel.locator("section").filter({ has: page.getByRole("heading", { level: 3, name: "Kỹ năng đạt", exact: true }) }),
  ).toContainText("Java");
  await expect(
    fitPanel.locator("section").filter({ has: page.getByRole("heading", { level: 3, name: "Kỹ năng thiếu", exact: true }) }),
  ).toContainText("SQL");
  await expect(page.getByText("Đăng nhập để xem mức phù hợp")).toHaveCount(0);

  // Mở danh sách việc làm: khung xem nhanh hiển thị điểm khớp của tin đang chọn và cập nhật khi đổi tin.
  await page.goto("/candidate/jobs");
  const cards = page.locator(".jb-list").getByRole("article");
  await expect(cards).toHaveCount(3);

  const preview = page.getByRole("complementary", { name: "Xem nhanh việc làm" });
  await expect(preview.getByRole("img", { name: "Điểm phù hợp 62%" })).toBeVisible();

  await cards.filter({ hasText: reactJob.title }).getByRole("link", { name: reactJob.title }).click();
  await expect(preview.getByRole("img", { name: "Điểm phù hợp 86%" })).toBeVisible();

  expect(fixture.matchRequests.some(url => url.pathname.endsWith(`/jobs/${javaJob.id}/match/me`))).toBe(true);
  expect(fixture.matchRequests.some(url => url.pathname.endsWith(`/jobs/${reactJob.id}/match/me`))).toBe(true);
});

test("a failing match card does not break the page and can be retried", async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 720 });
  const fixture = await boardFixtures(page, { failMatchDetail: true });

  await page.goto(`/candidate/jobs/${javaJob.id}`);
  await expect(page.getByRole("heading", { level: 1, name: javaJob.title })).toBeVisible();

  const fitPanel = page.getByRole("region", { name: "Mức phù hợp" });
  await expect(fitPanel).toContainText("Không lấy được điểm kỹ năng của ứng viên");
  const retryButton = fitPanel.getByRole("button", { name: "Thử lại", exact: true });
  await expect(retryButton).toBeVisible();

  const applyButton = page.getByRole("button", { name: "Ứng tuyển", exact: true });
  await expect(applyButton).toBeVisible();
  await expect(applyButton).toBeEnabled();

  await retryButton.click();
  await expect(page.getByRole("img", { name: "Điểm phù hợp 62%" })).toBeVisible();
  expect(fixture.matchRequests.length).toBe(2);
});

test("other roles see neither the card nor the prompt", async ({ page }) => {
  const fixture = await boardFixtures(page, { signedIn: false });
  await page.addInitScript(() => {
    localStorage.setItem(
      "rikkei-jobs-auth",
      JSON.stringify({
        state: {
          token: "test-token",
          user: {
            id: "30000000-0000-0000-0000-0000000000a1",
            fullName: "HR Test",
            email: "hr@example.test",
            role: "HR",
            companyId: "50000000-0000-0000-0000-000000000001",
            mustChangePassword: false,
          },
        },
        version: 0,
      }),
    );
  });

  await page.goto("/jobs/" + javaJob.id);
  await expect(page.getByRole("heading", { level: 1, name: javaJob.title })).toBeVisible();
  await expect(page.getByText(/Mức phù hợp/i)).toHaveCount(0);
  expect(fixture.matchRequests.length).toBe(0);
});

test("mobile sticky apply opens the application dialog on the detail page", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 640 });
  await boardFixtures(page);

  await page.goto(`/candidate/jobs/${javaJob.id}`);
  await expect(page.getByRole("heading", { level: 1, name: javaJob.title })).toBeVisible();

  // Ở màn hẹp có hai nút Ứng tuyển (đầu tin và thanh dính cuối màn hình), chọn nút trong thanh dính.
  const stickyApply = page.locator(".jb-mobile-apply").getByRole("button", { name: "Ứng tuyển", exact: true });
  await expect(stickyApply).toBeInViewport();
  await stickyApply.click();

  const dialog = page.getByRole("dialog");
  await expect(dialog).toBeVisible();
  await expect(dialog).toContainText(javaJob.title);

  await page.keyboard.press("Escape");
  await expect(dialog).toBeHidden();
  await expect(stickyApply).toBeFocused();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
