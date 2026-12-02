import { test, expect, type Page } from "@playwright/test";
import { apiFixtures, applicationId, jobId, userId } from "./ut01-fixtures";

const jobPath = `/jobs/${jobId}`;
const job = { id: jobId, title: "Java Developer", company: { id: "company-a", name: "Rikkei Software" }, skills: [], deadline: "2030-12-31T00:00:00Z", createdAt: "2026-11-25T00:00:00Z" };
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,OPTIONS" };

async function fixtures(page: Page, role = "CANDIDATE") {
  await apiFixtures(page);
  await page.route("**/api/v1/public/jobs**", route => route.fulfill({ headers: cors, json: new URL(route.request().url()).pathname.endsWith(jobId) ? job : { items: [job], total: 1, page: 1, size: 20 } }));
  await page.route("**/api/v1/skills", route => route.fulfill({ headers: cors, json: [] }));
  await page.route("**/api/v1/public/companies", route => route.fulfill({ headers: cors, json: [] }));
  await page.route("**/api/v1/jobs/*/match/me", route => route.fulfill({ status: 404, headers: cors, json: { code: "NOT_FOUND", message: "No match score" } }));
  await page.route("**/api/v1/auth/sso", route => route.fulfill({ headers: cors, json: { accessToken: "test-token", user: { id: userId, fullName: "Test", email: "test@example.test", role, companyId: null, mustChangePassword: false } } }));
}

test("applying from a public JD returns to that JD after SSO", async ({ page }) => {
  await fixtures(page);
  await page.goto(jobPath);
  await page.getByRole("button", { name: "Đăng nhập để ứng tuyển", exact: true }).first().click();
  await expect(page).toHaveURL(/\/login$/);
  await page.goto("/sso-callback?ticket=job-login-fixture");
  await expect(page).toHaveURL(new RegExp(`${jobPath}$`));
  await page.getByRole("button", { name: "Ứng tuyển", exact: true }).first().click();
  await expect(page.getByRole("dialog")).toContainText("Java Developer");
});

test("public JD return path is not used for another role", async ({ page }) => {
  await fixtures(page, "HR");
  await page.goto(jobPath);
  await page.getByRole("button", { name: "Đăng nhập để ứng tuyển", exact: true }).first().click();
  await expect(page).toHaveURL(/\/login$/);
  await page.goto("/sso-callback?ticket=hr-job-login-fixture");
  await expect(page).toHaveURL(/\/hr$/);
});

test("application job link opens the same JD from the public backend", async ({ page }) => {
  test.skip(process.env.NEXT_PUBLIC_JOB_PAGE_PATH !== "/jobs", "Requires the public jobs configuration");
  await fixtures(page);
  await page.goto("/sso-callback?ticket=application-fixture");
  await page.goto(`/candidate/applications/${applicationId}`);
  await page.getByRole("link", { name: "Xem tin tuyển dụng →", exact: true }).click();
  await expect(page).toHaveURL(new RegExp(`${jobPath}$`));
  await expect(page.getByRole("heading", { name: "Java Developer", exact: true })).toBeVisible();
});
