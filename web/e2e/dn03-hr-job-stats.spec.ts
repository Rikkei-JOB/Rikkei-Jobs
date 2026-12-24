import { test, expect, type Page } from "@playwright/test";

const companyId = "40000000-0000-0000-0000-000000000004";
const jobId = "50000000-0000-0000-0000-000000000004";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,DELETE,OPTIONS",
};

const job = {
  id: jobId,
  title: "Backend Developer Java",
  level: "JUNIOR",
  status: "APPROVED",
  deadline: "2027-01-03",
  updatedAt: "2026-11-19T00:00:00Z",
  requiredSkillCount: 3,
  rejectReason: null,
};

async function signIn(page: Page) {
  await page.addInitScript(
    (user) => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })),
    { id: "hr-user", fullName: "HR A", email: "hr@example.test", role: "HR", companyId, mustChangePassword: false },
  );
}

async function mockApi(page: Page, statsStatus: number) {
  await page.route("**/api/v1/**", async (route) => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const path = new URL(route.request().url()).pathname;

    if (path.endsWith("/auth/me")) {
      return route.fulfill({ headers: cors, json: { id: "hr-user", fullName: "HR A", role: "HR", companyId } });
    }
    if (path.endsWith("/companies/me/jobs/application-stats")) {
      if (statsStatus !== 200) {
        return route.fulfill({ status: statsStatus, headers: cors, json: { code: "EXTERNAL_UNAVAILABLE", message: "x" } });
      }
      return route.fulfill({
        headers: cors,
        json: {
          items: [{
            jobId,
            title: job.title,
            status: "APPROVED",
            deadline: job.deadline,
            counts: { SUBMITTED: 8, SCREENING: 0, INTERVIEW: 3, OFFER: 1, HIRED: 0, REJECTED: 0 },
            invitedCount: 18,
            appliedFromInviteCount: 3,
          }],
        },
      });
    }
    if (path.endsWith("/companies/me/jobs/summary")) {
      return route.fulfill({
        headers: cors,
        json: { total: 1, byStatus: { DRAFT: 0, PENDING: 0, APPROVED: 1, REJECTED: 0, CLOSED: 0 }, expiringSoon: 0 },
      });
    }
    if (path.endsWith("/companies/me/jobs")) {
      return route.fulfill({ headers: cors, json: { items: [job], total: 1, page: 1, size: 20 } });
    }
    if (path.endsWith("/companies/me")) {
      return route.fulfill({ headers: cors, json: { id: companyId, name: "RikkeiSoft", status: "ACTIVE" } });
    }
    return route.fulfill({ status: 404, headers: cors, json: { code: "NOT_FOUND", message: "x" } });
  });
}

test("DN-03 cột Ứng viên hiện số đơn và lối sang trang tìm ứng viên", async ({ page }) => {
  await signIn(page);
  await mockApi(page, 200);

  await page.goto("/hr/jobs");

  const cell = page.getByTestId(`job-applicants-${jobId}`);
  await expect(cell).toContainText("12");
  await expect(cell).toContainText("3 PV");
  await expect(cell).toContainText("1 offer");
  await expect(page.getByRole("link", { name: /Tìm ứng viên/ })).toHaveAttribute(
    "href",
    `/hr/jobs/${jobId}/candidates`,
  );
});

test("DN-03 recruitment lỗi thì cột hiện gạch ngang, bảng JD vẫn dùng được", async ({ page }) => {
  await signIn(page);
  await mockApi(page, 503);

  await page.goto("/hr/jobs");

  await expect(page.getByText("Backend Developer Java")).toBeVisible();
  const cell = page.getByTestId(`job-applicants-${jobId}`);
  await expect(cell.locator("span").first()).toHaveText("—");
  // NT-16: không có số đơn vẫn luôn có lối vào màn tìm ứng viên.
  await expect(cell.getByRole("link", { name: "Tìm ứng viên" })).toHaveAttribute("href", `/hr/jobs/${jobId}/candidates`);
});
