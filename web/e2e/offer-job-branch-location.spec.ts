import { test, expect, type Page } from "@playwright/test";

async function setup(page: Page, mode: "missing" | "inactive" | "retry" | "old") {
  const user = { id: "hr", role: "HR", companyId: "company", fullName: "HR", mustChangePassword: false };
  await page.addInitScript(user => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })), user);
  let locationReads = 0;
  await page.route("**/api/v1/**", route => {
    const request = route.request(), path = new URL(request.url()).pathname;
    const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,OPTIONS" };
    const json = (value: unknown) => route.fulfill({ headers, json: value });
    if (request.method() === "OPTIONS") return route.fulfill({ headers, status: 204 });
    if (path.endsWith("/auth/me")) return json(user);
    if (path.endsWith("/offer-location")) {
      locationReads++;
      if (mode === "old" || (mode === "retry" && locationReads === 1)) return route.fulfill({ headers, status: 503, json: { message: "Dịch vụ JD chưa sẵn sàng" } });
      if (mode === "missing") return json({ workLocation: null, blockedReason: "JD chưa có chi nhánh. Vui lòng cập nhật chi nhánh cho JD trước khi gửi offer." });
      if (mode === "inactive") return json({ workLocation: "Trụ sở — 123 Đường mới, Hà Nội", blockedReason: "Chi nhánh đã ngừng hoạt động. Vui lòng cập nhật chi nhánh cho JD trước khi gửi offer." });
      return json({ workLocation: "Trụ sở — 123 Đường mới, Hà Nội", blockedReason: null });
    }
    if (path.endsWith("/applications/a")) return json({
      id: "a", jobId: "job", jobTitle: "Java", companyId: "company", companyName: "Company", status: mode === "old" ? "OFFER" : "INTERVIEW",
      createdAt: "2026-12-01T00:00:00Z", updatedAt: "2026-12-01T00:00:00Z", candidate: { userId: "candidate", fullName: "Ứng viên", email: null },
      cvId: "cv", cvSnapshotUrl: "cv", coverLetter: null, match: null, rounds: [{ id: "round", applicationId: "a", roundNo: 1, name: "Final", interviewerEmail: "hr@example.test", result: "PASS", scheduledAt: null, schedule: { status: "DONE", startAt: "2026-12-01T00:00:00Z", endAt: "2026-12-01T01:00:00Z" } }],
      roundRevisions: [], history: [], allowedTransitions: [], offer: mode === "old" ? { id: "offer", status: "SENT", position: "Java", salary: 12000000, startDate: "2030-02-01", workLocation: "Địa chỉ offer cũ", responseDeadline: "2030-01-03T00:00:00Z", createdAt: "2026-12-01T00:00:00Z" } : null,
    });
    return json({ items: [], total: 0 });
  });
  await page.goto("/hr/recruitment/a?tab=offer");
  return () => locationReads;
}

for (const mode of ["missing", "inactive"] as const) {
  test(`offer blocks ${mode} branch`, async ({ page }) => {
    await setup(page, mode);
    await expect(page.getByText(mode === "missing" ? /JD chưa có chi nhánh/ : /Chi nhánh đã ngừng hoạt động/)).toBeVisible();
    await expect(page.getByLabel("Địa điểm làm việc")).toHaveAttribute("readonly", "");
    await expect(page.getByRole("button", { name: "Gửi offer", exact: true })).toBeDisabled();
  });
}

test("location failure blocks send and allows retry", async ({ page }) => {
  await setup(page, "retry");
  await expect(page.getByRole("button", { name: "Gửi offer", exact: true })).toBeDisabled();
  await page.getByRole("button", { name: "Thử lại địa điểm" }).click();
  await expect(page.getByLabel("Địa điểm làm việc")).toHaveValue("Trụ sở — 123 Đường mới, Hà Nội");
  await expect(page.getByRole("button", { name: "Gửi offer", exact: true })).toBeEnabled();
});

test("old offer displays saved location without a live branch dependency", async ({ page }) => {
  const reads = await setup(page, "old");
  await expect(page.getByText("Địa chỉ offer cũ", { exact: false })).toBeVisible();
  expect(reads()).toBe(0);
});

for (const width of [1440, 768, 390]) {
  test(`read-only location fits viewport ${width}`, async ({ page }) => {
    await page.setViewportSize({ width, height: 1000 });
    await setup(page, "inactive");
    const field = page.getByLabel("Địa điểm làm việc");
    await expect(field).toHaveValue("Trụ sở — 123 Đường mới, Hà Nội");
    await expect(field).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    await page.screenshot({ path: `../.superpowers/sdd/2026-12-09-offer-job-branch-location/offer-location-${width}.png`, fullPage: true });
  });
}
