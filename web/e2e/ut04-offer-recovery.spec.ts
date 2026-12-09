import { test, expect, type Page } from "@playwright/test";

async function setup(page: Page, onboarding = false) {
  if (onboarding) await page.clock.install({ time: new Date("2030-01-10T01:00:00Z") });
  const user = { id: "hr", role: "HR", companyId: "company", fullName: "HR", mustChangePassword: false };
  await page.addInitScript(user => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })), user);
  const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,OPTIONS" };
  let writes = 0, confirmed = false;
  let offer: Record<string, unknown> | null = onboarding ? { id: "offer", status: "ACCEPTED", position: "Java", salary: 20000000, startDate: "2030-01-10", workLocation: "Hà Nội", responseDeadline: "2030-01-05T00:00:00Z" } : null;
  await page.route("**/api/v1/**", route => {
    const req = route.request(), path = new URL(req.url()).pathname;
    const json = (body: unknown) => route.fulfill({ headers, json: body });
    if (req.method() === "OPTIONS") return route.fulfill({ headers, status: 204 });
    if (path.endsWith("/offer-location")) return route.fulfill({ headers: headers, json: {workLocation: "Trụ sở — 123 Đường mới, Hà Nội", blockedReason: null} });
    if (path.endsWith("/auth/me")) return json(user);
    if ((path.endsWith("/applications/a/offer") || path.endsWith("/confirm-onboard")) && req.method() === "POST") {
      writes++;
      if (writes === 1) return route.abort("failed");
      if (onboarding) { confirmed = true; return json({ confirmedAt: "2026-12-01T01:00:00Z" }); }
      offer = { ...req.postDataJSON(), id: "offer", status: "SENT" }; return json(offer);
    }
    const status = onboarding ? "HIRED" : offer ? "OFFER" : "INTERVIEW";
    if (path.endsWith("/applications/a")) return json({ id: "a", jobId: "job", jobTitle: "Java", companyId: "company", companyName: "Rikkei", status, candidate: { fullName: "Ứng viên", userId: "candidate" }, createdAt: "2026-12-01T00:00:00Z", rounds: [{ id: "round", applicationId: "a", roundNo: 1, name: "Kỹ thuật", interviewerEmail: "mentor@example.test", result: "PASS", score: 85, note: null, slots: [], schedule: { id: "ended", roundId: "round", slotId: "slot", startAt: "2026-12-01T00:00:00Z", endAt: "2026-12-01T01:00:00Z", status: "DONE", meetUrl: null } }], roundRevisions: [], history: [], offer, onboardConfirmedAt: confirmed ? "2026-12-01T01:00:00Z" : null });
    if (path.endsWith("/board")) return json({ jobId: "job", jobTitle: "Java", companyId: "company", companyName: "Rikkei", readOnly: false, withdrawnCount: 0, matchDataAvailable: true, columns: ["SUBMITTED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"].map(s => ({ status: s, count: s === status ? 1 : 0, hasMore: false, nextCursor: null, items: s === status ? [{ applicationId: "a", candidateName: "Ứng viên", matchScore: null, matchComputedAt: null, matchStale: false, appliedAt: "2026-12-01T00:00:00Z", nextInterviewAt: null }] : [] })) });
    return json({ items: [], total: 0 });
  });
  await page.goto("/hr/jobs/job/board?applicationId=a&boardTab=offer");
  return { writes: () => writes };
}

test("uncommitted offer timeout can retry after authoritative reconciliation", async ({ page }) => {
  const state = await setup(page);
  await page.getByLabel("Lương gross/tháng (VND)").fill("20000000");
  await page.getByLabel("Ngày bắt đầu").fill("2030-01-10");
  await expect(page.getByLabel("Địa điểm làm việc")).toHaveAttribute("readonly", "");
  await expect(page.getByLabel("Địa điểm làm việc")).toHaveValue("Trụ sở — 123 Đường mới, Hà Nội");
  await page.getByLabel("Hạn trả lời").fill("2030-01-05T12:00");
  await page.getByRole("button", { name: "Gửi offer", exact: true }).click();
  await expect(page.getByRole("button", { name: "Kiểm tra kết quả", exact: true })).toBeVisible();
  await expect(page.getByRole("tab", { name: "Phỏng vấn", exact: true })).toBeDisabled();
  await page.getByRole("button", { name: "Kiểm tra kết quả", exact: true }).click();
  await expect(page.getByRole("button", { name: "Gửi offer", exact: true })).toBeEnabled();
  await page.getByRole("button", { name: "Gửi offer", exact: true }).click();
  await expect.poll(state.writes).toBe(2);
  await expect(page.getByRole("dialog").getByText(/Trạng thái:.*Đã gửi/)).toBeVisible();
});

test("uncommitted onboarding timeout does not leave a silently disabled action", async ({ page }) => {
  const state = await setup(page, true);
  await page.getByRole("button", { name: "Xác nhận đã đi làm", exact: true }).click();
  await page.getByRole("button", { name: "Kiểm tra kết quả", exact: true }).click();
  await page.getByRole("button", { name: "Xác nhận đã đi làm", exact: true }).click();
  await expect.poll(state.writes).toBe(2);
  await expect(page.getByRole("dialog").getByText("Đã xác nhận đi làm:", { exact: true })).toBeVisible();
});
