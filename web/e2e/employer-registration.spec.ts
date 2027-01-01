import { expect, test, type Page } from "@playwright/test";

const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
};

test("admin gán doanh nghiệp và duyệt yêu cầu HR đang chờ", async ({ page }) => {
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
      { id: "submission", email: "first@example.test", fullName: "New HR", companyName: "Acme", createdAt: "2026-12-10", method: "GOOGLE" },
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
  await expect(page.getByText(/^Google · Acme/)).toBeVisible();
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

test("đăng ký HR bằng email kiểm tra cả hai phần và chờ admin duyệt, không tạo phiên", async ({ page }) => {
  test.setTimeout(60_000);
  await page.route("**/auth/register-hr", route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ headers });
    expect(route.request().postDataJSON().profile.companyEmail).toBe("contact@acme.test");
    return route.fulfill({ headers, status: 202 });
  });
  await page.goto("/login?tab=hr");
  await page.getByRole("button", { name: "Đăng ký", exact: true }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog.locator("#employer-email")).not.toHaveAttribute("readonly", "");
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

test("tab Doanh nghiệp không còn đăng nhập Google", async ({ page }) => {
  const googleCalls: string[] = [];
  page.on("request", r => { if (r.url().includes("/auth/google") || r.url().includes("accounts.google.com")) googleCalls.push(r.url()); });
  // Backend vẫn còn /auth/google: giả lập nó trả cấu hình để chắc giao diện không còn gọi.
  await page.route("**/auth/google/config", route => route.fulfill({ headers,
    json: { clientId: "demo.apps.googleusercontent.com", nonce: "test-nonce" } }));
  await page.goto("/login?tab=hr");
  await expect(page.locator("#hr-email")).toBeEnabled();
  await expect(page.getByRole("button", { name: /Google/ })).toHaveCount(0);
  await expect(page.locator("script[src*='accounts.google.com']")).toHaveCount(0);
  await page.getByRole("button", { name: "Đăng ký", exact: true }).click();
  await expect(page.getByRole("dialog").locator("#employer-confirmPassword")).toBeVisible();
  expect(googleCalls).toEqual([]);
});
