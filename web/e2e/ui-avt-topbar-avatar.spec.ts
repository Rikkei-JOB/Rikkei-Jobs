import { test, expect, type Page } from "@playwright/test";
import { mkdir } from "node:fs/promises";
import path from "node:path";
import { signIn, userId } from "./ut01-fixtures";

const profile = {
  userId,
  fullName: "Nguyễn Văn An",
  email: "candidate@example.test",
  dob: null,
  gender: null,
  phone: null,
  address: null,
  avatarUrl: null,
  headline: null,
  summary: null,
  program: "Kỹ sư",
  classCode: "KS25",
  courseName: "K25",
  visibility: "PRIVATE",
  updatedAt: "2026-11-13T01:00:00Z",
};

const fileUrl = "/api/v1/files/50000000-0000-0000-0000-000000000001";
const pngBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aXmUAAAAASUVORK5CYII=";
const pngBuffer = Buffer.from(pngBase64, "base64");
const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,DELETE,OPTIONS",
};

// Các endpoint danh sách trên trang hồ sơ và CV trả mảng rỗng để tránh lỗi dựng trang.
const arrayPaths = [
  "/profiles/me/educations",
  "/profiles/me/certificates",
  "/profiles/me/languages",
  "/profiles/me/portfolio",
  "/profiles/me/internships",
  "/profiles/me/skills",
  "/evaluations",
  "/profiles/me/review-history",
  "/skills",
  "/recruitment/me/employment-records",
  "/me/data-reports",
  "/profile/cvs",
];

interface SetupOptions {
  avatarUrl?: string | null;
  fileStatus?: number;
}

/** Giả lập API có trạng thái cho luồng ảnh đại diện trên thanh menu ứng viên. */
async function setup(page: Page, { avatarUrl = null, fileStatus = 200 }: SetupOptions = {}) {
  await signIn(page);
  const state = {
    avatarUrl,
    fileStatus,
    downloads: [] as string[],
  };

  await page.route("**/api/v1/**", async route => {
    const request = route.request();
    const method = request.method();
    const pathname = new URL(request.url()).pathname;

    if (method === "OPTIONS") {
      return route.fulfill({ status: 204, headers: cors });
    }
    if (method === "GET" && pathname.endsWith("/auth/me")) {
      return route.fulfill({
        headers: cors,
        json: {
          id: userId,
          fullName: profile.fullName,
          email: profile.email,
          role: "CANDIDATE",
          companyId: null,
          mustChangePassword: false,
        },
      });
    }
    if (method === "GET" && pathname.endsWith("/profiles/me")) {
      return route.fulfill({ headers: cors, json: { ...profile, avatarUrl: state.avatarUrl } });
    }
    if (method === "POST" && pathname.endsWith("/files")) {
      return route.fulfill({ status: 201, headers: cors, json: { url: fileUrl } });
    }
    if (method === "GET" && pathname === fileUrl) {
      state.downloads.push(request.headers().authorization ?? "");
      if (state.fileStatus === 500) {
        return route.fulfill({ status: 500, headers: cors, json: { code: "ERROR", message: "Lỗi" } });
      }
      return route.fulfill({ headers: { ...cors, "Content-Type": "image/png" }, body: pngBuffer });
    }
    if (method === "PUT" && pathname.endsWith("/profiles/me/avatar")) {
      const body = request.postDataJSON() as { fileUrl: string | null };
      state.avatarUrl = body.fileUrl;
      return route.fulfill({ headers: cors, json: { ...profile, avatarUrl: state.avatarUrl } });
    }
    if (method === "GET" && pathname.endsWith("/recruitment/me/notifications")) {
      return route.fulfill({
        headers: cors,
        json: { items: [], unreadCount: 0, total: 0, page: 1, size: 10 },
      });
    }
    if (method === "GET" && arrayPaths.some(suffix => pathname.endsWith(suffix))) {
      return route.fulfill({ headers: cors, json: [] });
    }
    return route.fulfill({ headers: cors, json: {} });
  });

  return state;
}

test("shows the uploaded avatar in the top bar immediately and downloads it once", async ({ page }) => {
  const state = await setup(page, { avatarUrl: null });
  await page.goto("/candidate/profile");

  await expect(page.locator(".candidate-avatar img")).toHaveCount(0);
  await expect(page.locator(".candidate-avatar")).toHaveText("VA");

  await page.getByLabel("Chọn ảnh đại diện").setInputFiles({
    name: "avatar.png",
    mimeType: "image/png",
    buffer: pngBuffer,
  });

  await expect(page.locator(".candidate-avatar img")).toBeVisible();
  await expect(page.getByAltText("Ảnh đại diện của bạn")).toHaveCount(1);
  expect(state.downloads).toEqual(["Bearer test-token"]);
});

test("keeps the top bar avatar after navigating to another candidate page", async ({ page }) => {
  const state = await setup(page, { avatarUrl: null });
  await page.goto("/candidate/profile");

  await expect(page.locator(".candidate-avatar img")).toHaveCount(0);
  await expect(page.locator(".candidate-avatar")).toHaveText("VA");

  await page.getByLabel("Chọn ảnh đại diện").setInputFiles({
    name: "avatar.png",
    mimeType: "image/png",
    buffer: pngBuffer,
  });
  await expect(page.locator(".candidate-avatar img")).toBeVisible();

  await page.getByRole("button", { name: "Tài khoản ứng viên" }).click();
  await page.getByRole("menuitem", { name: "CV của tôi" }).click();
  await page.waitForURL("**/candidate/cvs");

  await expect(page.locator(".candidate-avatar img")).toBeVisible();
  await expect.poll(() =>
    page.locator(".candidate-avatar img").evaluate((el: HTMLImageElement) => el.naturalWidth),
  ).toBeGreaterThan(0);
  expect(state.downloads).toHaveLength(1);
});

test("shows the saved avatar in the top bar when the page loads", async ({ page }) => {
  const state = await setup(page, { avatarUrl: fileUrl });
  await page.goto("/candidate/profile");

  await expect(page.locator(".candidate-avatar img")).toBeVisible();
  expect(state.downloads).toHaveLength(1);
});

test("returns to initials after removing the avatar", async ({ page }) => {
  await setup(page, { avatarUrl: fileUrl });
  page.on("dialog", dialog => dialog.accept());
  await page.goto("/candidate/profile");

  await expect(page.locator(".candidate-avatar img")).toBeVisible();
  await page.getByRole("button", { name: "Xoá ảnh đại diện" }).click();

  await expect(page.locator(".candidate-avatar img")).toHaveCount(0);
  await expect(page.locator(".candidate-avatar")).toHaveText("VA");
});

test("falls back to initials without an error when the image cannot be loaded", async ({ page }) => {
  const state = await setup(page, { avatarUrl: fileUrl, fileStatus: 500 });
  await page.goto("/candidate/profile");

  await expect.poll(() => state.downloads.length).toBeGreaterThan(0);
  await expect(page.getByRole("button", { name: "Tải lại ảnh" })).toBeVisible();
  await expect(page.locator(".candidate-avatar")).toHaveText("VA");
  await expect(page.locator(".candidate-avatar img")).toHaveCount(0);
  await expect(page.locator(".candidate-account [role=alert]")).toHaveCount(0);
});

test("does not download a file when the profile has no avatar", async ({ page }) => {
  const state = await setup(page, { avatarUrl: null });
  await page.goto("/candidate/profile");
  await page.waitForLoadState("networkidle");

  expect(state.downloads).toEqual([]);
  await expect(page.locator(".candidate-avatar")).toHaveText("VA");
});

for (const viewport of [
  { name: "desktop", width: 1440, height: 1000 },
  { name: "mobile", width: 390, height: 844 },
]) {
  test(`chụp ảnh thanh menu sau khi đổi avatar ${viewport.name}`, async ({ page }) => {
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    await setup(page, { avatarUrl: null });
    await page.goto("/candidate/profile");

    await page.getByLabel("Chọn ảnh đại diện").setInputFiles({
      name: "avatar.png",
      mimeType: "image/png",
      buffer: pngBuffer,
    });
    await expect(page.getByAltText("Ảnh đại diện của bạn")).toBeVisible();

    const tag = process.env.SHOT_TAG ?? "sau";
    const screenshotPath = path.resolve(
      "../docs/api/screenshots/UI-01/" + tag + "-profile-after-upload-" + viewport.name + ".png",
    );
    await mkdir(path.dirname(screenshotPath), { recursive: true });
    await page.evaluate(() => document.fonts.ready);
    await page.addStyleTag({ content: "nextjs-portal { display: none !important; }" });
    await page.screenshot({ path: screenshotPath, animations: "disabled" });
  });
}
