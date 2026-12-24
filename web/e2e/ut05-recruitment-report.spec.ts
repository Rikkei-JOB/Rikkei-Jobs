import { test, expect, type Page } from "@playwright/test";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";
import type { RecruitmentReport } from "../src/interface/recruitment-report";

test.use({ locale: "vi-VN" });

const company = "00000000-0000-0000-0000-0000000000a1";
const job = "05000000-0000-0000-0000-000000000001";
const secondJob = "05000000-0000-0000-0000-000000000002";
const otherCompany = "00000000-0000-0000-0000-0000000000b2";
const totals = { views: 10, applications: 5, interviews: 3, offers: 1, hires: 0 };
const zero = { views: 0, applications: 0, interviews: 0, offers: 0, hires: 0 };
const conversions: RecruitmentReport["conversions"] = [
  { fromStep: "VIEW", toStep: "APPLICATION", numerator: 5, denominator: 10, rate: 50, unit: "APPLICATIONS_PER_100_VIEWS" },
  { fromStep: "APPLICATION", toStep: "INTERVIEW", numerator: 3, denominator: 5, rate: 60, unit: "PERCENT" },
  { fromStep: "INTERVIEW", toStep: "OFFER", numerator: 1, denominator: 3, rate: 33.33, unit: "PERCENT" },
  { fromStep: "OFFER", toStep: "HIRED", numerator: 0, denominator: 1, rate: 0, unit: "PERCENT" },
];
const fixture: RecruitmentReport = {
  totals,
  funnel: [
    { step: "VIEW", count: 10, rate: null }, { step: "APPLICATION", count: 5, rate: 50 },
    { step: "INTERVIEW", count: 3, rate: 60 }, { step: "OFFER", count: 1, rate: 33.33 },
    { step: "HIRED", count: 0, rate: 0 },
  ],
  conversions,
  byJob: [
    { jobId: job, jobTitle: "UT-05 Java Developer", companyId: company, companyName: "UT-05 Công ty A", counts: totals },
    { jobId: secondJob, jobTitle: "UT-05 Frontend Developer", companyId: company, companyName: "UT-05 Công ty A", counts: zero },
  ],
  byCompany: [{ companyId: company, companyName: "UT-05 Công ty A", counts: totals }],
  byDay: [
    { day: "2026-12-04", counts: { ...totals, applications: 2 } },
    { day: "2026-12-06", counts: { ...zero, applications: 3 } },
    { day: "2026-12-07", counts: zero },
  ],
};

async function seedBrowserAuth(page: Page, auth: { accessToken: string; user: unknown }) {
  await page.addInitScript(({ accessToken, user }) => {
    localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: accessToken, user }, version: 0 }));
  }, auth);
}

async function mockApi(page: Page, role: "STAFF" | "HR") {
  const user = { id: "report-user", fullName: "UT-05", email: "ut05@example.test", role, companyId: role === "HR" ? company : null };
  await seedBrowserAuth(page, { accessToken: "report-test-token", user });
  const headers = {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Headers": "Authorization,Content-Type",
    "Access-Control-Allow-Methods": "GET,OPTIONS",
  };
  await page.route("**/api/v1/**", (route) => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers });
    const url = new URL(route.request().url());
    if (url.pathname.endsWith("/auth/me")) return route.fulfill({ headers, json: user });
    if (url.pathname.endsWith("/staff/companies")) return route.fulfill({ headers, json: { size: 100, total: 2,
      items: [{ id: company, name: "UT-05 Công ty A" }, { id: otherCompany, name: "UT-05 Công ty B" }] } });
    if (url.pathname.endsWith("/jobs")) {
      const items = url.searchParams.get("companyId") === otherCompany ? [] : [{ id: job, title: "UT-05 Java Developer" }];
      return route.fulfill({ headers, json: { items, size: 100, total: items.length } });
    }
    if (url.pathname.endsWith("/export")) {
      return route.fulfill({ headers, contentType: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", body: "test" });
    }
    if (url.pathname.endsWith("/reports/recruitment")) {
      const from = url.searchParams.get("from");
      if (from === "2026-01-01") {
        return route.fulfill({ headers, json: { ...fixture, totals: zero, byJob: [], byCompany: [],
          byDay: [{ day: from, counts: zero }], funnel: fixture.funnel.map(({ step }) => ({ step, count: 0, rate: null })),
          conversions: conversions.map((pair) => ({ ...pair, numerator: 0, denominator: 0, rate: null })) } });
      }
      if (from === "2026-02-01") return route.fulfill({ headers, status: 503, json: {} });
      return route.fulfill({ headers, json: fixture });
    }
    return route.fulfill({ headers, json: {} });
  });
}

test("STAFF xem tỷ lệ, lọc và xuất theo bộ lọc đã áp dụng", async ({ page }) => {
  await page.clock.setFixedTime(new Date("2026-12-15T17:30:00Z"));
  await mockApi(page, "STAFF");
  await page.goto("/staff/recruitment-report");
  await expect(page.getByLabel("Từ ngày")).toHaveValue("2026-11-17");
  await expect(page.getByLabel("Đến ngày")).toHaveValue("2026-12-16");
  await expect(page.getByText("60% (3/5)")).toBeVisible();
  await expect(page.getByRole("row", { name: /UT-05 Java Developer/ })).toContainText("10");

  await page.getByRole("combobox", { name: "Doanh nghiệp", exact: true }).selectOption(company);
  await page.getByRole("combobox", { name: "JD", exact: true }).selectOption(job);
  await page.getByLabel("Khóa", { exact: true }).fill(" UT-05 Java ");
  const applied = page.waitForRequest((request) => new URL(request.url()).searchParams.get("courseName") === "UT-05 Java");
  await page.getByRole("button", { name: "Áp dụng" }).click();
  await applied;
  await page.getByRole("combobox", { name: "Doanh nghiệp", exact: true }).selectOption(otherCompany);
  await expect(page.getByRole("combobox", { name: "JD", exact: true })).toHaveValue("");
  const exported = page.waitForRequest("**/reports/recruitment/export?**");
  await page.getByRole("button", { name: "Xuất Excel" }).click();
  const params = new URL((await exported).url()).searchParams;
  expect(params.get("companyId")).toBe(company);
  expect(params.get("jobId")).toBe(job);
  expect(params.get("courseName")).toBe("UT-05 Java");
});

test("HR xem kỳ trống và phân biệt lỗi tải", async ({ page }) => {
  await mockApi(page, "HR");
  await page.goto("/hr/recruitment-report");
  await expect(page.getByRole("heading", { name: "Báo cáo tuyển dụng" })).toBeVisible();
  await expect(page.getByRole("combobox", { name: "Doanh nghiệp", exact: true })).toHaveCount(0);
  await expect(page.getByLabel("Khóa", { exact: true })).toHaveCount(0);
  await page.getByLabel("Từ ngày").fill("2026-01-01");
  await page.getByRole("button", { name: "Áp dụng" }).click();
  await expect(page.getByText("Không có dữ liệu trong kỳ đã chọn.")).toBeVisible();
  await expect(page.getByText("— (0/0)").first()).toBeVisible();
  await page.getByLabel("Từ ngày").fill("2026-02-01");
  await page.getByRole("button", { name: "Áp dụng" }).click();
  await expect(page.getByRole("alert").filter({ hasText: "Không tải được báo cáo" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Xuất Excel" })).toBeDisabled();
});

test("HR xem kỳ đã áp dụng, sắp xếp JD và nhóm biểu đồ theo tuần", async ({ page }) => {
  await page.clock.setFixedTime(new Date("2026-12-15T17:30:00Z"));
  await mockApi(page, "HR");
  await page.goto("/hr/recruitment-report");
  await expect(page.getByText("60% (3/5)", { exact: true })).toBeVisible();
  await expect(page.getByText(/Đơn ứng tuyển trên lượt xem|Đơn trên 100 lượt xem|50 đơn \/ 100 lượt xem/i)).toHaveCount(0);

  await page.getByRole("button", { name: "7 ngày", exact: true }).click();
  await expect(page.getByLabel("Từ ngày")).toHaveValue("2026-12-10");
  await expect(page.getByText("17/11/2026 – 16/12/2026")).toBeVisible();
  await page.getByRole("button", { name: "Tháng này", exact: true }).click();
  await expect(page.getByLabel("Từ ngày")).toHaveValue("2026-12-01");
  await page.getByRole("combobox", { name: "JD", exact: true }).selectOption(job);
  await page.getByRole("button", { name: "Áp dụng" }).click();
  await expect(page.getByText("1/12/2026 – 16/12/2026")).toBeVisible();
  const exported = page.waitForRequest("**/reports/recruitment/export?**");
  await page.getByRole("button", { name: "Xuất Excel" }).click();
  const params = new URL((await exported).url()).searchParams;
  expect(params.get("from")).toBe("2026-12-01");
  expect(params.get("jobId")).toBe(job);

  const table = page.getByRole("table");
  const header = table.getByRole("columnheader", { name: "Ứng tuyển" });
  const sort = header.getByRole("button");
  await sort.click();
  await expect(header).toHaveAttribute("aria-sort", "descending");
  await expect(table.getByRole("row").nth(1)).toContainText("Java Developer");
  await sort.click();
  await expect(header).toHaveAttribute("aria-sort", "ascending");
  await expect(table.getByRole("row").nth(1)).toContainText("Frontend Developer");

  await page.getByRole("combobox", { name: "Nhóm thời gian" }).selectOption("week");
  const chart = page.getByRole("region", { name: "Hoạt động theo tuần (biểu đồ)" });
  await expect(chart.getByRole("listitem")).toHaveCount(2);
  await expect(chart.getByRole("listitem").first()).toContainText("5");

  for (const width of [768, 360]) {
    await page.setViewportSize({ width, height: 900 });
    await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
  }
});

test("ảnh nghiệm thu từ API và seed thật", async ({ page, request }) => {
  const api = process.env.UT05_LIVE_API;
  test.skip(!api, "Cần backend dev đã nạp seed UT-05");
  const login = await request.post(api + "/auth/login", { data: { email: "hr1@rikkeijobs.test", password: "Test@123" } });
  expect(login.ok()).toBeTruthy();
  await seedBrowserAuth(page, await login.json());
  await page.goto("/hr/recruitment-report");
  await page.getByLabel("Từ ngày").fill("2026-12-04");
  await page.getByLabel("Đến ngày").fill("2026-12-06");
  await page.getByRole("combobox", { name: "JD", exact: true }).selectOption(job);
  await page.getByRole("button", { name: "Áp dụng" }).click();
  await expect(page.getByText("60% (3/5)")).toBeVisible();
  await expect(page.getByRole("row", { name: /UT-05 Java Developer/ })).toContainText("10");
  const folder = resolve(__dirname, "../../docs/design/ut05-recruitment-report");
  mkdirSync(folder, { recursive: true });
  await page.screenshot({ path: resolve(folder, "hr-desktop.png"), fullPage: true, style: "nextjs-portal { display: none !important }" });
  await page.setViewportSize({ width: 390, height: 844 });
  await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
  await page.screenshot({ path: resolve(folder, "hr-mobile.png"), fullPage: true, style: "nextjs-portal { display: none !important }" });
});
