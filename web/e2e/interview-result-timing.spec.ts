import { test, expect, type Page } from "@playwright/test";
import { chooseOption } from "./select-menu";

const now = "2030-01-01T09:00:00Z";
const end = "2030-01-01T10:00:00Z";
async function fixture(page: Page, role: "HR" | "MENTOR", state: "missing" | "cancelled" | "ongoing" | "doneEarly" | "ended") {
  await page.clock.install({ time: new Date(now) });
  const user = { id: "reviewer", role, fullName: "Người đánh giá", email: "reviewer@example.test", companyId: role === "HR" ? "company" : null, mustChangePassword: false };
  await page.addInitScript(user => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })), user);
  const schedule = state === "missing" ? null : { id: "schedule", roundId: "round", slotId: "slot", startAt: "2030-01-01T08:30:00Z", endAt: state === "ended" ? now : end, status: state === "cancelled" ? "CANCELLED" : state === "doneEarly" ? "DONE" : "SCHEDULED", meetUrl: null };
  const round = { id: "round", applicationId: "application", roundNo: 1, name: "Kỹ thuật", interviewerEmail: user.email, scheduledAt: "2030-01-01T08:30:00Z", schedule, slots: [], result: "PENDING", note: null, createdAt: now };
  let writes = 0;
  await page.route("**/api/v1/**", route => {
    const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,PUT,OPTIONS" };
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers });
    const path = new URL(route.request().url()).pathname;
    let json: unknown = {};
    if (path.endsWith("/auth/me")) json = user;
    if (path.endsWith("/applications/application")) json = { id: "application", jobId: "job", jobTitle: "Java Developer", companyId: "company", companyName: "Rikkei", candidate: { userId: "candidate", fullName: "Ứng viên" }, status: "INTERVIEW", rounds: [round], roundRevisions: [], history: [], allowedTransitions: [], matchStatus: "UNAVAILABLE", createdAt: now };
    if (path.endsWith("/mentor/rounds")) json = { items: [{ jobTitle: "Java Developer", companyName: "Rikkei", applicationStatus: "INTERVIEW", round }], total: 1, page: 1, size: 100 };
    if (route.request().method() === "PUT") { writes++; Object.assign(round, route.request().postDataJSON()); json = round; }
    return route.fulfill({ headers, json });
  });
  await page.goto(role === "HR" ? "/hr/recruitment/application?tab=interviews" : "/mentor/reviews?tab=all");
  if (role === "HR") await page.getByRole("button", { name: "Cập nhật kết quả", exact: true }).click();
  else await page.getByRole("button", { name: "Đánh giá", exact: true }).click();
  return () => writes;
}

for (const role of ["HR", "MENTOR"] as const) {
  for (const state of ["missing", "cancelled", "ongoing", "doneEarly"] as const) {
    test(`${role}: blocks decisions for ${state} while permitting pending notes`, async ({ page }) => {
      const writes = await fixture(page, role, state);
      if (role === "HR") await expect(page.getByLabel("Kết quả vòng 1", { exact: true })).toBeDisabled();
      else {
        await expect(page.getByRole("radio", { name: "Đạt", exact: true })).toBeDisabled();
        await expect(page.getByRole("radio", { name: "Không đạt", exact: true })).toBeDisabled();
      }
      await expect(page.getByText(/Chỉ có thể cập nhật kết quả từ|Cần có lịch phỏng vấn đã xác nhận/).first()).toBeVisible();
      const note = role === "HR" ? page.getByLabel("Ghi chú vòng 1") : page.getByLabel(/Nhận xét chuyên môn/);
      await note.fill("Ghi chú chuẩn bị phỏng vấn");
      await page.getByRole("button", { name: role === "HR" ? "Lưu kết quả" : "Lưu đánh giá", exact: true }).click();
      await expect.poll(writes).toBe(1);
    });
  }
  test(`${role}: automatically unlocks exactly at end time`, async ({ page }) => {
    const writes = await fixture(page, role, "ongoing");
    await page.clock.runFor(3_600_001);
    if (role === "HR") await chooseOption(page.getByLabel("Kết quả vòng 1", { exact: true }), "PASS");
    else {
      await expect(page.getByRole("radio", { name: "Đạt", exact: true })).toBeEnabled();
      await page.getByText("Đạt", { exact: true }).click();
    }
    await page.getByRole("button", { name: role === "HR" ? "Lưu kết quả" : "Lưu đánh giá", exact: true }).click();
    await expect.poll(writes).toBe(1);
  });
}
