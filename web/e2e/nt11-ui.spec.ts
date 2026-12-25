import { expect, test, type Page } from "@playwright/test";
import { mkdir } from "node:fs/promises";
import { sessionCors } from "./session-cors";

const screens = [
  ["hr-interns", "/hr/interns", "/companies/me/interns", "Chưa có thực tập sinh được phân công cho doanh nghiệp."],
  ["admin-employers", "/admin/employers", "/auth/hr-requests", "Chưa có yêu cầu mới."],
  ["staff-employers", "/staff/employers", "/auth/hr-requests", "Chưa có yêu cầu mới."],
  ["candidate", "/candidate/invitations", "/recruitment/me/invitations", "Bạn chưa có lời mời nào."],
  ["hr", "/hr/jobs", "/companies/me/jobs", "Chưa có tin tuyển dụng"],
  ["staff", "/staff/jobs", "/staff/jobs", "Không còn JD chờ duyệt"],
  ["admin", "/admin/users", "/admin/users", "Không có tài khoản khớp bộ lọc."],
  ["mentor", "/mentor/evaluations", "/mentor/evaluation-tasks", "Bạn chưa phụ trách thực tập sinh nào."],
  ["admin-skills", "/admin/skills", "/admin/skills", "Không có kỹ năng khớp bộ lọc."],
  ["admin-reports", "/admin/data-reports", "/admin/data-reports", "Không có báo cáo nào đang chờ xử lý."],
  ["admin-templates", "/admin/evaluation-templates", "/admin/evaluation-templates", "Chưa có mẫu phiếu nào."],
  ["admin-logs", "/admin/change-logs", "/admin/change-logs", "Chưa có thay đổi nào."],
  ["candidate-practice", "/candidate/interview-practice", "/me/interview-practices", "Bạn chưa luyện buổi nào."],
  ["candidate-logs", "/candidate/contact-access-logs", "/me/contact-access-logs", "Chưa có công ty nào xem liên hệ của bạn."],
  ["staff-logs", "/staff/contact-access-logs", "/staff/contact-access-logs", "Không có lượt xem phù hợp bộ lọc."],
  ["staff-requests", "/staff/contact-requests", "/staff/contact-requests", "Không có yêu cầu phù hợp."],
  ["admin-ai", "/admin/ai-logs", "/admin/ai-logs", "Không có lần gọi nào khớp bộ lọc."],
  ["staff-sync", "/staff/sync", "/staff/sync-runs", "Chưa có lần đồng bộ nào."],
  ["staff-candidates", "/staff/sync", "/staff/sync/candidates", "Không tìm thấy ứng viên."],
  ["staff-applications", "/staff/applications", "/recruitment/staff/applications", "Không có đơn phù hợp."],
  ["admin-applications", "/admin/applications", "/recruitment/staff/applications", "Không có đơn phù hợp."],
  ["candidate-assistant", "/candidate/assistant", "/me/conversations", "Chưa có hội thoại nào."],
  ["staff-board", "/staff/recruitment-board", "/staff/companies", "Không tìm thấy công ty."],
  ["home-companies", "/", "/public/companies", "Chưa có công ty đang tuyển."],
  ["home-jobs", "/", "/public/jobs", "Chưa có tin tuyển dụng đang mở."],
  ["companies", "/companies", "/public/companies", "Chưa có công ty"],
] as const;

const evidence = "../docs/api/screenshots/NT-11";

async function checkLayout(page: Page, name: string) {
  await page.evaluate(async () => {
    await document.fonts.ready;
    window.scrollTo({ top: 0, behavior: "instant" });
    await new Promise(requestAnimationFrame);
  });
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(page.viewportSize()!.width);
  await expect(page.getByText(/Invalid Date|\bNaN\b/)).toHaveCount(0);
  if (process.env.NT11_EVIDENCE === "1") {
    await mkdir(evidence, { recursive: true });
    await page.screenshot({ path: `${evidence}/${name}-${page.viewportSize()!.width}.jpg`,
      quality: 82, fullPage: true, animations: "disabled" });
  }
}

for (const width of [375, 1366]) {
  test.describe(`NT-11 ${width}px`, () => {
    test.use({ viewport: { width, height: width === 375 ? 812 : 768 } });

    for (const [screen, path, endpoint, empty] of screens) {
      const role = path.split("/")[1];
      test(`${screen}: tải, lỗi, thử lại và danh sách rỗng`, async ({ page, baseURL }) => {
        const cors = sessionCors(baseURL);
        const user = { id: "sample", fullName: "Nguyễn Minh An", role: role.toUpperCase(),
          email: "sample@example.test", companyId: role === "hr" ? "company" : null, mustChangePassword: false };
        const reference = "web-00000000-0000-4000-8000-000000000011";
        if (!endpoint.startsWith("/public/")) await page.addInitScript(({ user, reference }) => {
          localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { reference, user }, version: 0 }));
        }, { user, reference });
        let resume!: () => void;
        const hold = new Promise<void>(resolve => { resume = resolve; });
        let offline = true;
        await page.route("**/api/v1/**", async route => {
          const request = route.request();
          const url = new URL(request.url()).pathname;
          const ok = (json: unknown) => route.fulfill({ headers: cors, json });
          if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
          if (url.endsWith("/auth/me")) return ok(user);
          if (url.endsWith("/companies/me")) return ok({ id: "company", name: "Công ty Mẫu", status: "ACTIVE" });
          if (url.endsWith("/ai/status")) return ok({
            enabled: true, message: null, dailyLimit: 20, usedToday: 0, remainingToday: 20, resetAt: "2026-12-15T00:00:00+07:00",
          });
          if (url.endsWith("/admin/ai-usage/summary")) return ok({
            from: "2026-12-01", to: "2026-12-14", byDay: [], byFeature: [],
            total: { total: 0, ok: 0, error: 0, blocked: 0, tokensIn: 0, tokensOut: 0 },
          });
          // A partially populated summary must not take down the HR list.
          if (screen === "hr" && width === 375 && url.endsWith("/jobs/summary")) return ok({ total: 0 });
          if (url.endsWith("/summary")) return ok({
            total: 0, locked: 0,
            byRole: { HR: 0, ADMIN: 0, CANDIDATE: 0, STAFF: 0, MENTOR: 0 },
            byStatus: { DRAFT: 0, PENDING: 0, APPROVED: 0, REJECTED: 0, CLOSED: 0 },
          });
          if (url === "/api/v1" + endpoint && offline) {
            await hold;
            if (screen === "home-companies") return ok({ items: [] });
            return route.fulfill({ status: 400, headers: cors, json: { code: "INVALID_REQUEST", message: "Không tải được danh sách." } });
          }
          if (["/api/v1/auth/hr-requests", "/api/v1/public/companies", "/api/v1/me/conversations", "/api/v1/skills", "/api/v1/staff/sync/candidates", "/api/v1/admin/skills", "/api/v1/admin/evaluation-templates", "/api/v1/me/interview-practices"].includes(url)) return ok([]);
          return ok({ items: [], total: 0, page: 1, size: 20, totalPages: 0 });
        });
        const started = page.waitForRequest(request =>
          request.method() === "GET" && new URL(request.url()).pathname === "/api/v1" + endpoint);
        try {
          await Promise.all([started, page.goto(path, { waitUntil: "domcontentloaded" })]);
          const target = screen === "home-companies" ? page.locator('[aria-labelledby="companies-title"]')
            : screen === "home-jobs" ? page.locator('[aria-labelledby="featured-title"]') : page;
          await expect(target.getByRole("status").filter({ visible: true }).first()).toBeVisible();
          if (endpoint === "/auth/hr-requests" || screen === "hr-interns") {
            await expect(page.locator('[role="status"] svg[class*="animate-spin"]').first()).toBeVisible();
          }
          await expect(page.getByText(empty)).toHaveCount(0);
          await checkLayout(page, screen + "-loading");
        } finally {
          resume();
        }
        const error = endpoint === "/auth/hr-requests" ? "Không tải được yêu cầu duyệt."
          : screen === "home-companies" ? "Không tải được danh sách công ty."
          : screen === "home-jobs" ? "Chưa thể tải việc làm." : "Không tải được danh sách.";
        await expect(page.getByText(error).first()).toBeVisible();
        const retry = page.getByRole("button", { name: "Thử lại", exact: true }).first();
        await expect(retry).toBeVisible();
        await expect(page.getByText(empty)).toHaveCount(0);
        await checkLayout(page, screen + "-error");
        offline = false;
        await retry.click();
        await expect(page.getByText(empty).first()).toBeVisible();
        await expect(retry).toHaveCount(0);
        await checkLayout(page, screen + "-empty");
      });
    }

    test("form đăng nhập hiện lỗi theo ô và chặn gửi lặp", async ({ page, baseURL }) => {
      const cors = sessionCors(baseURL);
      let release!: () => void;
      const submitted = new Promise<void>(resolve => { release = resolve; });
      let attempts = 0;
      await page.route("**/api/v1/auth/login", async route => {
        if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
        attempts++;
        await submitted;
        return route.fulfill({ status: 401, headers: cors, json: { message: "Thông tin đăng nhập không đúng." } });
      });
      await page.addInitScript(() => {
        localStorage.setItem("rikkei-jobs-auth", JSON.stringify({
          state: { token: "old.fake.token", user: { role: "HR" } }, version: 0,
        }));
      });
      const response = await page.goto("/login");
      await expect.poll(() => page.evaluate(() => localStorage.getItem("rikkei-jobs-auth"))).not.toContain("old.fake.token");
      expect(response?.headers()["content-security-policy"]).toContain("frame-ancestors 'none'");
      expect(response?.headers()["x-frame-options"]).toBe("DENY");
      await page.getByRole("tab", { name: "Doanh nghiệp" }).click();
      const submit = page.locator('form button[type="submit"]');
      await submit.click();
      await expect(page.locator("#hr-email-error")).toBeVisible();
      await expect(page.locator("#hr-password-error")).toBeVisible();
      await checkLayout(page, "login-validation");
      await page.locator("#hr-email").fill("sample@example.test");
      await page.locator("#hr-password").fill("demo-password-123");
      await submit.click();
      try {
        await expect.poll(() => attempts).toBe(1);
        await expect(submit).toBeDisabled();
      } finally {
        release();
      }
      await expect(page.getByRole("alert").filter({ hasText: "Thông tin đăng nhập không đúng." })).toBeVisible();
      await expect(submit).toBeEnabled();
      expect(attempts).toBe(1);
    });
  });
}
