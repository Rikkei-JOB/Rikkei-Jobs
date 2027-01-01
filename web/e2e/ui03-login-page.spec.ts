import { expect, test, type Page } from "@playwright/test";

const SLIDE = "Ảnh hoạt động Rikkei Jobs";
const SLOGAN = "Việc làm IT chất lượng, tuyển dụng dựa trên năng lực thật";
const LEAD = "Kết nối hồ sơ năng lực xác thực từ LMS, thực tập IOC với doanh nghiệp công nghệ đang tuyển dụng.";
const slide = (page: Page) => page.getByRole("region", { name: SLIDE });
const form = (page: Page) => page.locator("section[aria-labelledby='login-title']");
const radialLayers = (page: Page) =>
  page.locator("main").evaluate((el) => (getComputedStyle(el).backgroundImage.match(/radial-gradient\(/g) ?? []).length);
async function expectNoHorizontalOverflow(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
}

test.describe("UI-03 nền trang login", () => {
  test("vùng chính có gradient và lớp chấm", async ({ page }) => {
    await page.goto("/login");
    expect(await radialLayers(page)).toBe(3);
    expect(await page.locator("main").evaluate((el) => getComputedStyle(el).backgroundImage)).toContain("linear-gradient(");
  });
  test("trang quên mật khẩu giữ nền cũ", async ({ page }) => {
    await page.goto("/forgot-password");
    expect(await radialLayers(page)).toBe(2);
  });
});

test.describe("UI-03 bố cục", () => {
  test("máy tính: slide bên trái, form bên phải", async ({ page }) => {
    await page.setViewportSize({ width: 1366, height: 900 });
    await page.goto("/login");
    const s = (await slide(page).boundingBox())!, f = (await form(page).boundingBox())!;
    expect(s.x).toBeLessThan(f.x);
    await expectNoHorizontalOverflow(page);
  });
  test("điện thoại: form lên trước", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await page.goto("/login");
    const s = (await slide(page).boundingBox())!, f = (await form(page).boundingBox())!;
    expect(f.y).toBeLessThan(s.y);
    await expectNoHorizontalOverflow(page);
    // Thứ tự DOM trùng thứ tự nhìn, để Tab đi form trước.
    const first = page.locator(`main section[aria-labelledby='login-title'], main [aria-label='${SLIDE}']`).first();
    await expect(first).toHaveAttribute("aria-labelledby", "login-title");
  });
  test("form nằm trên thẻ nền trắng", async ({ page }) => {
    await page.goto("/login");
    expect(await form(page).evaluate((el) => getComputedStyle(el).backgroundColor)).not.toBe("rgba(0, 0, 0, 0)");
  });
});

test.describe("UI-03 khẩu hiệu", () => {
  test("một h1, khẩu hiệu h2 và câu giới thiệu", async ({ page }) => {
    await page.setViewportSize({ width: 1366, height: 900 });
    await page.goto("/login");
    await expect(page.locator("h1")).toHaveCount(1);
    await expect(page.locator("h1")).toHaveText("Đăng nhập");
    await expect(page.getByRole("heading", { level: 2, name: SLOGAN })).toBeVisible();
    await expect(page.getByText(LEAD)).toBeVisible();
  });
  test("điện thoại ẩn câu giới thiệu", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await page.goto("/login");
    await expect(page.getByRole("heading", { level: 2, name: SLOGAN })).toBeVisible();
    await expect(page.getByText(LEAD)).toBeHidden();
  });
});
