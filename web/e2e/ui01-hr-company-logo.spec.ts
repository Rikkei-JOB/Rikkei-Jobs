import { test, expect, type Page } from "@playwright/test";
import { mkdir } from "node:fs/promises";
import path from "node:path";

const companyId = "40000000-0000-0000-0000-000000000003";
const createdAt = "2026-11-25T02:00:00Z";
const updatedAt = "2026-11-25T02:00:00Z";
const pngBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aXmUAAAAASUVORK5CYII=";
const pngBuffer = Buffer.from(pngBase64, "base64");

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,DELETE,OPTIONS",
};

// Các đường dẫn danh sách phân trang trên /hr và /staff trả trang rỗng để trang không báo lỗi khi dựng.
const emptyPagePaths = [
  "/companies/me/jobs",
  "/recruitment/hr/applications",
  "/recruitment/companies/me/interviews",
  "/staff/jobs",
  "/staff/profile-reviews",
  "/recruitment/staff/applications",
  "/staff/companies",
  "/staff/sync-runs",
];

interface SetupOptions {
  role?: "HR" | "STAFF";
  logoUrl?: string | null;
  companyMeStatus?: number;
}

/** Giả lập phiên đăng nhập và toàn bộ API /api/v1/** cho luồng logo công ty của HR. */
async function setup(
  page: Page,
  { role = "HR", logoUrl = null, companyMeStatus = 200 }: SetupOptions = {},
) {
  const user =
    role === "STAFF"
      ? {
          id: "staff-user",
          fullName: "Staff A",
          email: "staff@example.test",
          role: "STAFF" as const,
          companyId: null,
          mustChangePassword: false,
        }
      : {
          id: "hr-user",
          fullName: "HR A",
          email: "hr@example.test",
          role: "HR" as const,
          companyId,
          mustChangePassword: false,
        };

  await page.addInitScript(
    u =>
      localStorage.setItem(
        "rikkei-jobs-auth",
        JSON.stringify({ state: { token: "test-token", user: u }, version: 0 }),
      ),
    user,
  );

  const state = {
    company: {
      id: companyId,
      name: "Rikkei Solutions",
      taxCode: "0100000000",
      industry: null as string | null,
      size: null as string | null,
      address: null as string | null,
      city: null as string | null,
      website: null as string | null,
      logoUrl,
      description: null as string | null,
      status: "ACTIVE" as const,
      createdAt,
      updatedAt,
    },
    calls: {
      companyMe: 0,
    },
  };

  await page.route("**/api/v1/**", async route => {
    const request = route.request();
    const method = request.method();
    const pathname = new URL(request.url()).pathname;
    const json = (data: unknown, status = 200) =>
      route.fulfill({ status, headers: cors, json: data });

    if (method === "OPTIONS") {
      return route.fulfill({ status: 204, headers: cors });
    }

    // Xử lý ảnh logo trước các nhánh khác vì URL ảnh cũng đi qua /api/v1/companies/logos/...
    if (pathname.includes("/companies/logos/")) {
      return route.fulfill({
        headers: { ...cors, "Content-Type": "image/png" },
        body: pngBuffer,
      });
    }

    if (method === "GET" && pathname.endsWith("/auth/me")) {
      return json(user);
    }

    if (method === "POST" && pathname.endsWith("/companies/me/logo")) {
      state.company.logoUrl = "/companies/logos/new-logo.png";
      return json(state.company);
    }

    if (method === "GET" && pathname.endsWith("/companies/me")) {
      state.calls.companyMe += 1;
      if (companyMeStatus === 500) {
        return json({ code: "ERROR", message: "Lỗi" }, 500);
      }
      return json(state.company);
    }

    if (method === "GET" && pathname.endsWith(`/public/companies/${companyId}`)) {
      return json({
        id: companyId,
        name: "Rikkei Solutions",
        logoUrl: state.company.logoUrl,
        industry: null,
        size: null,
        city: null,
        openJobs: 0,
        address: null,
        website: null,
        description: null,
      });
    }

    if (method === "GET" && pathname.endsWith("/public/companies")) {
      return json([
        {
          id: companyId,
          name: "Rikkei Solutions",
          logoUrl: state.company.logoUrl,
          industry: null,
          size: null,
          city: null,
          openJobs: 0,
        },
      ]);
    }

    if (method === "GET" && pathname.includes("/public/jobs")) {
      return json({ items: [], total: 0, page: 1, size: 20 });
    }

    if (method === "GET" && pathname.endsWith("/skills")) {
      return json([]);
    }

    if (
      method === "GET" &&
      (pathname.endsWith("/companies/me/jobs/summary") || pathname.endsWith("/staff/jobs/summary"))
    ) {
      return json({
        total: 0,
        byStatus: { DRAFT: 0, PENDING: 0, APPROVED: 0, REJECTED: 0, CLOSED: 0 },
        expiringSoon: 0,
      });
    }

    if (method === "GET" && pathname.endsWith("/companies/me/jobs/application-stats")) {
      return json({ items: [] });
    }

    if (method === "GET" && emptyPagePaths.some(suffix => pathname.endsWith(suffix))) {
      return json({ items: [], total: 0, page: 1, size: 20 });
    }

    return json({});
  });

  return state;
}

test("shows the company logo in the HR top bar", async ({ page }) => {
  await setup(page, { logoUrl: "/companies/logos/old-logo.png" });
  await page.goto("/hr");

  const topbarLogo = page.locator(".hr-avatar img");
  await expect(topbarLogo).toBeVisible();
  await expect(topbarLogo).toHaveAttribute("src", /old-logo\.png/);
});

test("shows the user's initials when the company has no logo", async ({ page }) => {
  const state = await setup(page, { logoUrl: null });
  await page.goto("/hr");

  await expect.poll(() => state.calls.companyMe).toBeGreaterThan(0);
  await expect(page.locator(".hr-avatar")).toHaveText("HA");
  await expect(page.locator(".hr-avatar img")).toHaveCount(0);
});

test("updates the top bar right after the logo changes", async ({ page }) => {
  await setup(page, { logoUrl: null });
  await page.goto("/hr/company");

  await page.getByTestId("logo-input").setInputFiles({
    name: "logo.png",
    mimeType: "image/png",
    buffer: pngBuffer,
  });
  await page.getByRole("button", { name: "Dùng ảnh này" }).click();

  const topbarLogo = page.locator(".hr-avatar img");
  await expect(topbarLogo).toBeVisible();
  await expect(topbarLogo).toHaveAttribute("src", /new-logo\.png/);
});

test("keeps the new logo on other HR pages", async ({ page }) => {
  await setup(page, { logoUrl: null });
  await page.goto("/hr/company");

  await page.getByTestId("logo-input").setInputFiles({
    name: "logo.png",
    mimeType: "image/png",
    buffer: pngBuffer,
  });
  await page.getByRole("button", { name: "Dùng ảnh này" }).click();

  const topbarLogo = page.locator(".hr-avatar img");
  await expect(topbarLogo).toBeVisible();
  await expect(topbarLogo).toHaveAttribute("src", /new-logo\.png/);

  await page.getByRole("link", { name: "Rikkei Jobs, trang chủ HR" }).click();
  await expect(page).toHaveURL(/\/hr$/);

  await expect(topbarLogo).toBeVisible();
  await expect(topbarLogo).toHaveAttribute("src", /new-logo\.png/);
});

test("falls back to initials without an alert when the company request fails", async ({ page }) => {
  const state = await setup(page, { companyMeStatus: 500 });
  await page.goto("/hr");

  await expect.poll(() => state.calls.companyMe).toBeGreaterThan(0);
  await expect(page.locator(".hr-avatar")).toHaveText("HA");
  await expect(page.locator(".hr-avatar img")).toHaveCount(0);
  await expect(page.locator(".hr-account [role=alert]")).toHaveCount(0);
  await expect(page.locator(".hr-header [role=alert]")).toHaveCount(0);
});

test("does not request the company for staff accounts", async ({ page }) => {
  const state = await setup(page, { role: "STAFF" });
  await page.goto("/staff");
  await page.waitForLoadState("networkidle");

  await expect(page.locator(".hr-avatar")).toHaveText("SA");
  await expect(page.locator(".hr-avatar img")).toHaveCount(0);
  expect(state.calls.companyMe).toBe(0);
});

test("shows the new logo on the public company page after a change", async ({ page }) => {
  await setup(page, { logoUrl: "/companies/logos/old-logo.png" });
  await page.goto(`/companies/${companyId}`);

  const publicLogo = page.locator('img[alt^="Logo "]');
  await expect(publicLogo).toBeVisible();
  await expect(publicLogo).toHaveAttribute("src", /old-logo\.png/);

  // Điều hướng trong ứng dụng sang /hr qua nút trên thanh menu công khai (Base UI Button render Link mang role="button").
  await page.getByRole("button", { name: /Vào không gian.*HR/ }).click();
  await expect(page).toHaveURL(/\/hr$/);

  await page.getByRole("button", { name: "Tài khoản HR" }).click();
  await page.getByRole("menuitem", { name: "Thông tin công ty" }).click();
  await expect(page).toHaveURL(/\/hr\/company$/);

  await page.getByTestId("logo-input").setInputFiles({
    name: "logo.png",
    mimeType: "image/png",
    buffer: pngBuffer,
  });
  await page.getByRole("button", { name: "Dùng ảnh này" }).click();
  // Chờ ảnh trên thân trang hồ sơ công ty đổi xong để xác nhận upload đã hoàn tất trước khi lùi trang.
  await expect(page.locator('img[alt^="Logo "]').first()).toHaveAttribute("src", /new-logo\.png/);

  await page.goBack();
  await expect(page).toHaveURL(/\/hr$/);
  await page.goBack();
  await expect(page).toHaveURL(new RegExp(`/companies/${companyId}$`));

  await expect(publicLogo).toBeVisible();
  await expect(publicLogo).toHaveAttribute("src", /new-logo\.png/);
});

for (const viewport of [
  { name: "desktop", width: 1440, height: 1000 },
  { name: "mobile", width: 390, height: 844 },
]) {
  test(`chụp ảnh thanh menu HR sau khi đổi logo ${viewport.name}`, async ({ page }) => {
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    await setup(page, { logoUrl: "/companies/logos/old-logo.png" });
    await page.goto("/hr");

    await expect(page.getByRole("button", { name: "Tài khoản HR" })).toBeVisible();
    await page.waitForLoadState("networkidle");
    await page.evaluate(() => document.fonts.ready);
    await page.addStyleTag({ content: "nextjs-portal { display: none !important; }" });

    const tag = process.env.SHOT_TAG ?? "sau";
    const screenshotPath = path.resolve(
      "../docs/api/screenshots/UI-01/" + tag + "-hr-topbar-logo-" + viewport.name + ".png",
    );
    await mkdir(path.dirname(screenshotPath), { recursive: true });
    await page.screenshot({ path: screenshotPath, animations: "disabled" });
  });
}
