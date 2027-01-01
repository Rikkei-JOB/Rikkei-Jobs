import { expect, test, type Page } from "@playwright/test";

const SLIDE = "Ảnh hoạt động Rikkei Jobs";
const SLOGAN = "Việc làm IT chất lượng, tuyển dụng dựa trên năng lực thật";
const LEAD = "Kết nối hồ sơ năng lực xác thực từ LMS, thực tập IOC với doanh nghiệp công nghệ đang tuyển dụng.";
const slide = (page: Page) => page.getByRole("region", { name: SLIDE });
const form = (page: Page) => page.locator("section[aria-labelledby='login-title']");
const dot = (page: Page, n: number) => page.getByRole("button", { name: `Ảnh ${n} trên 3` });
const radialLayers = (page: Page) =>
  page.locator("main").evaluate((el) => (getComputedStyle(el).backgroundImage.match(/radial-gradient\(/g) ?? []).length);
async function expectNoHorizontalOverflow(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
}
async function expectActive(page: Page, n: number) {
  await expect(dot(page, n)).toHaveAttribute("aria-current", "true");
}
// Slide đặt data-ready sau khi hydrate xong (sau effect hẹn giờ tự chuyển), nên sự kiện và timer đã sẵn sàng.
async function waitForHydration(page: Page) {
  await expect(slide(page)).toHaveAttribute("data-ready", "true");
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

test.describe("UI-03 chấm slide", () => {
  test("bỏ điều khiển cũ", async ({ page }) => {
    await page.goto("/login");
    for (const name of ["Ảnh trước", "Ảnh tiếp theo", "Tạm dừng", "Phát ảnh"])
      await expect(page.getByRole("button", { name, exact: true })).toHaveCount(0);
    await expect(slide(page).getByText("1 / 3")).toHaveCount(0);
  });
  test("3 chấm ở giữa, chấm đầu đang chọn, vùng bấm đủ lớn", async ({ page }) => {
    await page.setViewportSize({ width: 1366, height: 900 });
    await page.goto("/login");
    await expectActive(page, 1);
    const g = (await page.getByRole("group", { name: "Chọn ảnh" }).boundingBox())!;
    const s = (await slide(page).boundingBox())!;
    expect(Math.abs(g.x + g.width / 2 - (s.x + s.width / 2))).toBeLessThanOrEqual(4);
    // Nhóm chấm có nền tối riêng để không chìm trên ảnh sáng.
    expect(await page.getByRole("group", { name: "Chọn ảnh" }).evaluate((el) => getComputedStyle(el).backgroundColor)).not.toBe("rgba(0, 0, 0, 0)");
    for (const n of [1, 2, 3]) {
      const b = (await dot(page, n).boundingBox())!;
      expect(b.width).toBeGreaterThanOrEqual(24);
      expect(b.height).toBeGreaterThanOrEqual(24);
    }
  });
  test("bấm chấm đổi ảnh", async ({ page }) => {
    await page.goto("/login");
    await waitForHydration(page);
    await dot(page, 3).click();
    await expectActive(page, 3);
    await expect(dot(page, 1)).not.toHaveAttribute("aria-current", "true");
    const visible = slide(page).locator("img:not([aria-hidden='true'])");
    await expect(visible).toHaveCount(1);
    await expect(visible).toHaveAttribute("src", /japan-career-talk/);
  });
  test("ảnh lỗi vẫn giữ khung và chữ", async ({ page }) => {
    await page.route("**/brand/*.webp", (route) => route.fulfill({ status: 404 }));
    await page.goto("/login");
    expect((await slide(page).boundingBox())!.height).toBeGreaterThan(200);
    await expect(page.getByRole("heading", { level: 2, name: SLOGAN })).toBeVisible();
  });
});

test.describe("UI-03 tự chuyển", () => {
  test.beforeEach(async ({ page }) => { await page.clock.install(); });

  test("tự chuyển sau 5 giây và quay vòng", async ({ page }) => {
    await page.goto("/login");
    await waitForHydration(page);
    await page.clock.fastForward(4_000); await expectActive(page, 1);
    await page.clock.fastForward(2_000); await expectActive(page, 2);
    // fastForward chỉ bắn mỗi timer tối đa một lần: tua từng nhịp 5 giây.
    await page.clock.fastForward(5_000); await expectActive(page, 3);
    await page.clock.fastForward(5_000); await expectActive(page, 1);
  });
  test("rê chuột thì dừng, rời đi thì chạy tiếp", async ({ page }) => {
    await page.goto("/login");
    await waitForHydration(page);
    await slide(page).hover();
    await page.clock.fastForward(6_000); await expectActive(page, 1);
    await page.mouse.move(0, 0);
    await page.clock.fastForward(6_000); await expectActive(page, 2);
  });
  test("focus vào chấm thì dừng", async ({ page }) => {
    await page.goto("/login");
    await waitForHydration(page);
    await dot(page, 1).focus();
    await page.clock.fastForward(6_000); await expectActive(page, 1);
  });
  test("bấm chấm thì ngừng hẳn", async ({ page }) => {
    await page.goto("/login");
    await waitForHydration(page);
    await dot(page, 2).click();
    await page.mouse.move(0, 0);
    await dot(page, 2).blur();
    await page.clock.fastForward(20_000); await expectActive(page, 2);
  });
  test("giảm chuyển động thì không tự chuyển", async ({ page }) => {
    await page.emulateMedia({ reducedMotion: "reduce" });
    await page.goto("/login");
    await waitForHydration(page);
    await page.clock.fastForward(20_000); await expectActive(page, 1);
    await dot(page, 3).click(); await expectActive(page, 3);
  });
});

test.describe("UI-03 vuốt", () => {
  test.use({ hasTouch: true });
  test("vuốt sang trái chuyển ảnh kế", async ({ page }) => {
    await page.goto("/login");
    await waitForHydration(page);
    await slide(page).dispatchEvent("touchstart", { touches: [{ identifier: 0, clientX: 300, clientY: 200 }] });
    await slide(page).dispatchEvent("touchend", { changedTouches: [{ identifier: 0, clientX: 200, clientY: 200 }] });
    await expectActive(page, 2);
  });
});

test.describe("UI-03 M2: không còn Google Sign-In", () => {
  test("CSP không còn nguồn Google Sign-In", async ({ page }) => {
    const response = await page.goto("/login");
    const csp = response?.headers()["content-security-policy"] ?? "";
    expect(csp).not.toContain("accounts.google.com");
    expect(csp).toContain("https://api.cloudinary.com");
    expect(csp).toContain("frame-ancestors 'none'");
  });
  test("chính sách quyền riêng tư bỏ Google Sign-In, giữ Google Meet", async ({ page }) => {
    await page.goto("/privacy");
    await expect(page.getByText("Google Sign-In Data (HR accounts)")).toHaveCount(0);
    await expect(page.getByText("Đăng nhập bằng Google (tài khoản HR)")).toHaveCount(0);
    await expect(page.getByText("Google Meet OAuth Data (per-company connection):")).toBeVisible();
    await expect(page.getByText("Kết nối Google Meet doanh nghiệp:")).toBeVisible();
  });
});
