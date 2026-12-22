import { expect, test, type Page } from "@playwright/test";

const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
};

test("HR can use password when no Google client is configured", async ({ page }) => {
  await page.route("**/auth/google/config", route => route.fulfill({ headers, json: { clientId: "", nonce: "" } }));
  const options = page.waitForResponse(r => r.url().endsWith("/auth/google/config") && r.request().method() === "GET");
  await page.goto("/login?tab=hr");
  await options;
  await expect(page.locator("#hr-email")).toBeEnabled();
  await expect(page.getByRole("button", { name: "Đăng nhập qua Google" })).toBeDisabled();
  await expect(page.locator("#google-login-status")).toContainText("Đang chờ cấu hình Google");
  await expect(page.locator("script[src*='accounts.google.com']")).toHaveCount(0);
});

test("HR cannot access Jobs until Admin approves a Google link", async ({ page }) => {
  test.setTimeout(90_000);
  await page.route("**/auth/google/config", route => route.fulfill({ headers,
    json: { clientId: "demo.apps.googleusercontent.com", nonce: "test-nonce" } }));
  await page.route("https://accounts.google.com/gsi/client", route => route.fulfill({
    contentType: "application/javascript",
    body: `window.google = {accounts:{id:{
      initialize(config) { this.config = config },
      renderButton(node, options) {
        if (options.size !== "medium" || options.text !== "signin_with" || !options.width) throw new Error("Expected responsive generic sign-in");
        if (this.config.nonce !== "test-nonce") throw new Error("nonce");
        const btn = document.createElement("button");
        btn.style.width = options.width + "px";
        btn.style.fontSize = "14px";
        btn.style.lineHeight = "20px";
        btn.textContent = "Test Google";
        btn.onclick = () => this.config.callback({credential:"test-credential"});
        node.appendChild(btn);
      }
    }}}`,
  }));
  let approved = false;
  await page.route("**/auth/google", route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ headers });
    const data = route.request().postDataJSON();
    expect(data.credential).toBe("test-credential");
    if (!approved && !data.profile) return route.fulfill({ status: 409, headers, json: { code: "GOOGLE_PROFILE_REQUIRED", errors: { email: "hr@example.test" } } });
    if (!approved) {
      expect(data.profile.fullName).toBe("Anh Nguyen");
      expect(data.password).toBeUndefined();
      return route.fulfill({ headers, status: 403, json: { code: "GOOGLE_PENDING", message: "Đang chờ duyệt" } });
    }
    return route.fulfill({ headers, json: { accessToken: "hr-fixture", mustChangePassword: false,
      user: { role: "HR", email: "hr@example.test", fullName: "HR Test", companyId: "demo", id: "hr-fixture" } } });
  });
  await page.goto("/login?tab=hr");
  const google = page.getByRole("button", { name: "Test Google" });
  await expect(google).toBeVisible();
  for (const width of [1366, 320, 375, 768]) {
    await page.setViewportSize({ width, height: 860 });
    await expect.poll(async () => {
      const box = await google.boundingBox();
      const login = await page.locator("#hr-email").boundingBox();
      return box && login ? Math.abs(box.width - login.width) : Infinity;
    }).toBeLessThan(2);
    // The SDK's 20px line box must stay unscaled even when the login panel grows.
    await expect.poll(async () => (await google.boundingBox())?.height).toBe(20);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
  }
  await google.click();
  await expect(page.locator("#employer-email")).toHaveValue("hr@example.test");
  await expect(page.locator("#employer-email")).toHaveAttribute("readonly", "");
  await expect(page.locator("#employer-password")).toHaveCount(0);
  await fillEmployer(page);
  await page.getByRole("button", { name: "Gửi yêu cầu duyệt" }).click();
  await expect(page.getByText("Đang chờ duyệt")).toBeVisible();
  await expect(page).toHaveURL(/login/);
  approved = true;
  await page.getByRole("button", { name: "Test Google" }).click();
  await expect(page).toHaveURL(/\/hr$/, { timeout: 30_000 });
  expect(await page.evaluate(() => JSON.stringify(localStorage))).not.toContain("test-credential");
});

test("Admin assigns a company and authorizes a pending Google HR request", async ({ page }) => {
  test.setTimeout(90_000);
  const admin = { id: "admin1", role: "ADMIN", fullName: "Admin", email: "admin@example.test", mustChangePassword: false };
  await page.addInitScript(user => {
    localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "admin-fixture", user }, version: 0 }));
  }, admin);
  let approved = false;
  const company = { id: "acme", name: "Acme", taxCode: "1234567890", status: "ACTIVE", hrCount: 0, jdCount: 0 };
  await page.route("**/api/v1/**", route => {
    const path = new URL(route.request().url()).pathname;
    const cors = { ...headers, "Access-Control-Allow-Headers": "Authorization,Content-Type" };
    if (route.request().method() === "OPTIONS") return route.fulfill({ headers: cors });
    if (path.endsWith("/auth/me")) return route.fulfill({ headers: cors, json: admin });
    if (path.endsWith("/hr-requests")) return route.fulfill({ headers: cors, json: approved ? [] : [
      { id: "submission", email: "first@example.test", fullName: "New HR", companyName: "Acme", createdAt: "2026-12-10" },
    ] });
    if (path.endsWith("/hr-onboarding")) return route.fulfill({ headers: cors, json: { items: [company], total: 1, size: 20, page: 1 } });
    if (path.endsWith("/acme/hr-accounts")) {
      expect(route.request().postDataJSON()).toEqual({ email: "first@example.test", fullName: "New HR" });
      return route.fulfill({ headers: cors, json: {} });
    }
    if (path.endsWith("/hr-requests/submission")) {
      expect(route.request().postDataJSON()).toEqual({ approve: true, companyId: "acme" });
      approved = true;
      return route.fulfill({ headers: cors, status: 204 });
    }
    return route.fulfill({ headers: cors, json: {} });
  });
  await page.goto("/admin/employers");
  await page.getByRole("button", { name: "Xem xét" }).click();
  const approve = page.getByRole("button", { name: "Duyệt tài khoản" });
  await expect(approve).toBeDisabled();
  await page.getByLabel("Gán doanh nghiệp").selectOption("acme");
  await approve.click();
  await expect(page.getByText(/Đã duyệt tài khoản/)).toBeVisible();
  expect(approved).toBeTruthy();
});

async function fillEmployer(page: Page) {
  for (const [field, value] of Object.entries({ companyName: "Acme", companyEmail: "contact@acme.test",
    companyPhone: "0901112222", address: "Ha Noi", fullName: "Anh Nguyen", recruiterPhone: "0912223333" })) {
    await page.locator("#employer-" + field).fill(value);
  }
  await page.locator("#employer-companyType").selectOption({ index: 1 });
  await page.locator("#employer-industry").selectOption({ index: 1 });
  await page.getByRole("radio", { name: "Nam", exact: true }).check();
}

test("HR email registration validates both sections and waits for admin without a session", async ({ page }) => {
  test.setTimeout(60_000);
  await page.route("**/auth/google/config", route => route.fulfill({ headers, json: { clientId: "", nonce: "" } }));
  await page.route("**/auth/register-hr", route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ headers });
    expect(route.request().postDataJSON().profile.companyEmail).toBe("contact@acme.test");
    return route.fulfill({ headers, status: 202 });
  });
  await page.goto("/login?tab=hr");
  await page.getByRole("button", { name: "Đăng ký", exact: true }).click();
  const dialog = page.getByRole("dialog");
  const submit = dialog.getByRole("button", { name: "Đăng ký", exact: true });
  for (const width of [1366, 375]) {
    await page.setViewportSize({ width, height: 820 });
    expect(await dialog.evaluate(el => el.scrollWidth <= el.clientWidth)).toBeTruthy();
  }
  await submit.click();
  await expect(dialog.locator("#employer-companyName-error")).toBeVisible();
  await fillEmployer(page);
  await page.locator("#employer-email").fill("hr@acme.test");
  await page.locator("#employer-password").fill("Fixture123");
  await page.locator("#employer-confirmPassword").fill("Mismatch1");
  await submit.click();
  await expect(dialog.getByText("Mật khẩu nhập lại không khớp")).toBeVisible();
  await page.locator("#employer-confirmPassword").fill("Fixture123");
  await submit.click();
  await expect(dialog.getByText(/Hồ sơ đang chờ Admin/)).toBeVisible();
  await expect(page).toHaveURL(/login/);
});
