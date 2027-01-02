import { test, expect, type Page } from "@playwright/test";
import type { UpskillingSummary } from "../src/interface/upskilling";

type TestRole = "STAFF" | "MENTOR" | "ADMIN" | "HR";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
};

/** Giả lập phiên đăng nhập trong localStorage và chặn toàn bộ API để không gọi backend thật. */
async function signIn(page: Page, role: TestRole) {
  const user = {
    id: `${role.toLowerCase()}-user`,
    fullName: `Người dùng ${role}`,
    email: `${role.toLowerCase()}@example.test`,
    role,
    companyId: null,
    mustChangePassword: false,
  };

  await page.addInitScript(
    authUser =>
      localStorage.setItem(
        "rikkei-jobs-auth",
        JSON.stringify({ state: { token: "test-token", user: authUser }, version: 0 }),
      ),
    user,
  );

  await page.route("**/api/v1/**", route => {
    if (route.request().method() === "OPTIONS") {
      return route.fulfill({ status: 204, headers: cors });
    }
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith("/auth/me")) {
      return route.fulfill({ headers: cors, json: user });
    }
    // Dữ liệu tối thiểu cho các endpoint tổng hợp để trang tổng quan không ném lỗi làm hỏng shell.
    if (path.endsWith("/jobs/summary")) {
      return route.fulfill({
        headers: cors,
        json: { total: 0, expiringSoon: 0, byStatus: { DRAFT: 0, PENDING: 0, APPROVED: 0, REJECTED: 0, CLOSED: 0 } },
      });
    }
    if (path.endsWith("/staff/upskilling/summary")) {
      return route.fulfill({
        headers: cors,
        json: { learningCount: 0, completedCount: 0, topMissingSkills: [] } satisfies UpskillingSummary,
      });
    }
    if (path.endsWith("/admin/users/summary")) {
      return route.fulfill({
        headers: cors,
        json: { total: 0, locked: 0, byRole: { CANDIDATE: 0, HR: 0, MENTOR: 0, STAFF: 0, ADMIN: 0 } },
      });
    }
    if (path.endsWith("/skills")) {
      return route.fulfill({ headers: cors, json: [] });
    }
    return route.fulfill({ headers: cors, json: { items: [], total: 0, page: 1, size: 20 } });
  });
}

test("staff desktop menu has direct links and four dropdown groups", async ({ page }) => {
  await signIn(page, "STAFF");
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/staff");

  const nav = page.getByRole("navigation", { name: "Menu cán bộ", exact: true });
  await expect(nav).toBeVisible();

  for (const label of ["Tổng quan", "Doanh nghiệp"]) {
    await expect(nav.getByRole("link", { name: label, exact: true })).toBeVisible();
  }
  for (const label of ["Duyệt", "Tuyển dụng", "Thực tập & đào tạo", "Hệ thống"]) {
    await expect(nav.getByRole("button", { name: label, exact: true })).toBeVisible();
  }
  await expect(nav.getByRole("button")).toHaveCount(4);
  await expect(nav.getByRole("link", { name: "Ghép thực tập", exact: true })).toHaveCount(0);
  // Ba mục tuyển dụng nằm trong nhóm "Tuyển dụng", không còn là link trực tiếp trên thanh ngang.
  for (const label of ["Bảng tuyển dụng", "Đơn ứng tuyển", "Báo cáo tuyển dụng"]) {
    await expect(nav.getByRole("link", { name: label, exact: true })).toHaveCount(0);
  }
  await expect(nav.getByRole("link", { name: "Tổng quan", exact: true })).toHaveAttribute("aria-current", "page");

  // Không còn thanh bên quản trị hay các nhóm rail cũ của cán bộ.
  await expect(page.getByLabel("Thanh bên quản trị")).toHaveCount(0);
  await expect(nav.getByRole("group")).toHaveCount(0);
});

test("staff dropdown opens, navigates and marks the group current", async ({ page }) => {
  await signIn(page, "STAFF");
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/staff");

  const nav = page.getByRole("navigation", { name: "Menu cán bộ", exact: true });
  const reviewButton = nav.getByRole("button", { name: "Duyệt", exact: true });

  await reviewButton.click();
  await expect(page.getByRole("menuitem", { name: "Duyệt hồ sơ", exact: true })).toBeVisible();
  await expect(page.getByRole("menuitem", { name: "Duyệt JD", exact: true })).toBeVisible();
  await expect(page.getByRole("menuitem", { name: "Mở liên hệ", exact: true })).toBeVisible();

  await page.getByRole("menuitem", { name: "Duyệt JD", exact: true }).click();
  await expect(page).toHaveURL(/\/staff\/jobs$/);
  await expect(reviewButton).toHaveAttribute("data-current", "");

  // Nhóm "Tuyển dụng": đủ ba mục, đi tới Đơn ứng tuyển và nhóm được đánh dấu đang chọn.
  const recruitmentButton = nav.getByRole("button", { name: "Tuyển dụng", exact: true });
  await recruitmentButton.click();
  for (const label of ["Bảng tuyển dụng", "Đơn ứng tuyển", "Báo cáo tuyển dụng"]) {
    await expect(page.getByRole("menuitem", { name: label, exact: true })).toBeVisible();
  }
  await page.getByRole("menuitem", { name: "Đơn ứng tuyển", exact: true }).click();
  await expect(page).toHaveURL(/\/staff\/applications$/);
  await expect(recruitmentButton).toHaveAttribute("data-current", "");

  // Nhóm "Thực tập & đào tạo": mở, đi tới Đào tạo bổ sung và nhóm được đánh dấu đang chọn.
  const trainingButton = nav.getByRole("button", { name: "Thực tập & đào tạo", exact: true });
  await trainingButton.click();
  await expect(page.getByRole("menuitem", { name: "Ghép thực tập", exact: true })).toBeVisible();
  await page.getByRole("menuitem", { name: "Đào tạo bổ sung", exact: true }).click();
  await expect(page).toHaveURL(/\/staff\/upskilling$/);
  await expect(page.getByRole("group", { name: "Đang học: 0 ứng viên" })).toBeVisible();
  await expect(trainingButton).toHaveAttribute("data-current", "");

  // Mở nhóm "Hệ thống" rồi bấm Escape phải đóng menu thả xuống.
  await nav.getByRole("button", { name: "Hệ thống", exact: true }).click();
  await expect(page.getByRole("menuitem", { name: "Báo cáo", exact: true })).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(page.getByRole("menuitem", { name: "Báo cáo", exact: true })).toHaveCount(0);
});

test("staff account menu has profile link and no change-password", async ({ page }) => {
  await signIn(page, "STAFF");
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/staff");

  await page.getByRole("button", { name: "Tài khoản cán bộ" }).click();
  const profileItem = page.getByRole("menuitem", { name: "Hồ sơ cá nhân" });
  await expect(profileItem).toBeVisible();
  await expect(profileItem).toHaveAttribute("href", "/staff/profile");
  await expect(page.getByRole("menuitem", { name: "Đăng xuất" })).toBeVisible();
  await expect(page.getByText("Đổi mật khẩu")).toHaveCount(0);
});

test("mentor desktop menu links to internship evaluations", async ({ page }) => {
  await signIn(page, "MENTOR");
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/mentor");

  const nav = page.getByRole("navigation", { name: "Menu Mentor", exact: true });
  await expect(nav.getByRole("link", { name: "Tổng quan", exact: true })).toHaveAttribute("aria-current", "page");
  await expect(nav.getByRole("link", { name: "Lịch phỏng vấn", exact: true })).toHaveCount(0);
  await expect(nav.getByRole("link", { name: "Đánh giá", exact: true })).toHaveCount(0);

  const evaluations = nav.getByRole("link", { name: "Phiếu đánh giá", exact: true });
  await evaluations.click();
  await expect(page).toHaveURL(/\/mentor\/evaluations$/);
  await expect(evaluations).toHaveAttribute("aria-current", "page");

  await page.getByRole("button", { name: "Tài khoản Mentor" }).click();
  const profileItem = page.getByRole("menuitem", { name: "Hồ sơ cá nhân" });
  await expect(profileItem).toBeVisible();
  await expect(profileItem).toHaveAttribute("href", "/mentor/profile");
  await expect(page.getByText("Đổi mật khẩu")).toHaveCount(0);
});

test("staff mobile menu lists every item with group headings", async ({ page }) => {
  await signIn(page, "STAFF");
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/staff");

  await expect(page.getByRole("navigation", { name: "Menu cán bộ", exact: true })).toBeHidden();

  await page.getByRole("button", { name: "Mở menu cán bộ" }).click();
  const mobileNav = page.getByRole("navigation", { name: "Menu cán bộ di động", exact: true });
  await expect(mobileNav).toBeVisible();

  const items = [
    "Tổng quan",
    "Duyệt hồ sơ",
    "Duyệt JD",
    "Mở liên hệ",
    "Duyệt doanh nghiệp",
    "Bảng tuyển dụng",
    "Đơn ứng tuyển",
    "Doanh nghiệp",
    "Ghép thực tập",
    "Đào tạo bổ sung",
    "Báo cáo tuyển dụng",
    "Đồng bộ dữ liệu",
    "Báo cáo",
    "Nhật ký liên hệ",
  ];
  await expect(mobileNav.getByRole("link")).toHaveCount(items.length);
  for (const label of items) {
    await expect(mobileNav.getByRole("link", { name: label, exact: true })).toBeVisible();
  }
  await expect(mobileNav.getByText("Duyệt", { exact: true })).toBeVisible();
  await expect(mobileNav.getByText("Tuyển dụng", { exact: true })).toBeVisible();
  await expect(mobileNav.getByText("Thực tập & đào tạo", { exact: true })).toBeVisible();
  await expect(mobileNav.getByText("Hệ thống", { exact: true })).toBeVisible();

  await expect(mobileNav.getByRole("link", { name: "Báo cáo tuyển dụng", exact: true }))
    .toHaveAttribute("href", "/staff/recruitment-report");

  await mobileNav.getByRole("link", { name: "Báo cáo", exact: true }).click();
  await expect(page).toHaveURL(/\/staff\/reports$/);
  await expect(mobileNav).toHaveCount(0);
});

/** Menu ngang của HR và cán bộ phải nằm gọn một hàng trên màn laptop (không đè chip tài khoản, trang không cuộn ngang). */
const LAPTOP_SHELLS = [
  { role: "STAFF", home: "/staff", nav: "Menu cán bộ", account: "Tài khoản cán bộ", openMenu: "Mở menu cán bộ" },
  { role: "HR", home: "/hr", nav: "Menu HR", account: "Tài khoản HR", openMenu: "Mở menu HR" },
] as const;

for (const shell of LAPTOP_SHELLS) {
  for (const width of [1200, 1280, 1366]) {
    test(`${shell.role.toLowerCase()} desktop menu fits one row at ${width}px`, async ({ page }) => {
      await signIn(page, shell.role);
      await page.setViewportSize({ width, height: 800 });
      await page.goto(shell.home);

      const nav = page.getByRole("navigation", { name: shell.nav, exact: true });
      await expect(nav).toBeVisible();
      await expect(page.getByRole("button", { name: shell.openMenu })).toBeHidden();

      const navBox = await nav.boundingBox();
      const accountBox = await page.getByRole("button", { name: shell.account }).boundingBox();
      expect(navBox && accountBox).toBeTruthy();
      expect(navBox!.x + navBox!.width).toBeLessThanOrEqual(accountBox!.x);
      expect(accountBox!.x + accountBox!.width).toBeLessThanOrEqual(width);
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    });
  }
}

test("staff menu collapses to hamburger at 1199px", async ({ page }) => {
  await signIn(page, "STAFF");
  await page.setViewportSize({ width: 1199, height: 800 });
  await page.goto("/staff");

  await expect(page.getByRole("navigation", { name: "Menu cán bộ", exact: true })).toBeHidden();
  await expect(page.getByRole("button", { name: "Mở menu cán bộ" })).toBeVisible();
});

test("admin keeps the sidebar", async ({ page }) => {
  await signIn(page, "ADMIN");
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/admin");

  await expect(page.getByLabel("Thanh bên quản trị")).toBeVisible();
  await expect(page.getByRole("navigation", { name: "Menu cán bộ" })).toHaveCount(0);
});

test("hr keeps change-password in the account menu", async ({ page }) => {
  await signIn(page, "HR");
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/hr");

  await page.getByRole("button", { name: "Tài khoản HR" }).click();
  await expect(page.getByRole("menuitem", { name: "Đổi mật khẩu" })).toBeVisible();
  await expect(page.getByRole("menuitem", { name: "Thông tin công ty" })).toBeVisible();
});
