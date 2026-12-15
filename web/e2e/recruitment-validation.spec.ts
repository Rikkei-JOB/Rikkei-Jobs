import { test, expect, type Page } from "@playwright/test";
import { chooseOption } from "./select-menu";
import { mkdirSync } from "node:fs";
test.use({ timezoneId: "America/New_York" });

const time = "2030-01-01T00:00:00Z";
async function fixture(page: Page, status = "INTERVIEW", result = "PASS", confirmed = true, role: "HR" | "MENTOR" = "HR") {
  await page.clock.install({ time: new Date(time) });
  const user = { id: "reviewer", role, companyId: role === "HR" ? "company" : null, fullName: role, mustChangePassword: false };
  await page.addInitScript(user => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test", user }, version: 0 })), user);
  const schedule = { id: "schedule", roundId: "round", slotId: "slot", startAt: "2029-12-31T22:00:00Z", endAt: "2029-12-31T23:00:00Z", status: "DONE", meetUrl: null };
  const round = { id: "round", applicationId: "app", roundNo: 1, name: "Kỹ thuật", interviewerEmail: "mentor@example.test", scheduledAt: schedule.startAt, schedule: confirmed ? schedule : null, slots: [], result, note: "Nhận xét cũ", createdAt: time };
  const baseOffer = { id: "offer-1", applicationId: "app", version: 1, position: "Java Developer", salary: 12000000, startDate: "2030-01-03", responseDeadline: "2030-01-02T00:00:00Z", status: status === "HIRED" ? "ACCEPTED" : "SENT", workLocation: "Hà Nội", note: null, createdAt: time };
  let offer: Record<string, unknown> | null = status === "INTERVIEW" ? null : baseOffer;
  const history: Record<string, unknown>[] = offer ? [offer] : [];
  const writes: Record<string, unknown>[] = [];
  await page.route("**/api/v1/**", route => {
    const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,PUT,OPTIONS" };
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers });
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith("/offer-location")) return route.fulfill({ headers, json: { workLocation: "Trụ sở — 123 Đường mới, Hà Nội", blockedReason: null } });
    let json: unknown = {};
    if (path.endsWith("/auth/me")) json = user;
    if (path.endsWith("/mentor/rounds")) json = { items: [{ jobTitle: "Java Developer", companyName: "Rikkei", applicationStatus: status, round }], total: 1, page: 1, size: 100 };
    if (path.endsWith("/applications/app")) json = { id: "app", jobId: "job", jobTitle: "Java Developer", companyId: "company", companyName: "Rikkei", candidate: { userId: "candidate", fullName: "Ứng viên" }, status, rounds: [round], roundRevisions: [], history: [], offerHistory: [...history].reverse(), offer, allowedTransitions: [], matchStatus: "UNAVAILABLE", createdAt: time };
    if (path.endsWith("/offer/revoke")) {
      const body = route.request().postDataJSON(); writes.push(body);
      offer = { ...offer, status: "REVOKED", revokeReason: body.reason, revokedAt: time, revokedBy: user.id }; history[0] = offer; status = "INTERVIEW"; json = offer;
    } else if (path.endsWith("/offer") && route.request().method() === "POST") {
      const body = route.request().postDataJSON(); writes.push(body);
      offer = { ...baseOffer, ...body, id: `offer-${history.length + 1}`, version: history.length + 1, status: "SENT" }; if (offer) history.push(offer); status = "OFFER"; json = offer;
    } else if (path.endsWith("/rounds/round") && route.request().method() === "PUT") {
      const body = route.request().postDataJSON(); writes.push(body); Object.assign(round, body); json = round;
    } else if (path.endsWith("/confirm-onboard")) { writes.push({ onboard: true }); json = { confirmedAt: new Date().toISOString() }; }
    return route.fulfill({ headers, json });
  });
  return writes;
}
async function terms(page: Page) {
  await page.getByLabel("Lương gross/tháng (VND)").fill("15000000");
  await page.getByLabel("Ngày bắt đầu", { exact: true }).fill("2030-01-03");
  await expect(page.getByLabel("Địa điểm làm việc")).toHaveValue("Trụ sở — 123 Đường mới, Hà Nội");
  await page.getByLabel("Hạn trả lời", { exact: true }).fill("2030-01-02T16:00");
}
async function capture(page: Page, name: string) {
  mkdirSync("../docs/design/recruitment-validation", { recursive: true });
  await page.evaluate(async () => {
    await document.fonts.ready;
    window.scrollTo(0, 0);
    await new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve())));
  });
  await page.screenshot({ path: `../docs/design/recruitment-validation/${name}.png`, fullPage: await page.getByRole("dialog").count() === 0, style: "nextjs-portal { display:none !important; }" });
}

test("offer calendar validates Vietnam dates even outside the Vietnam browser timezone", async ({ page }) => {
  const writes = await fixture(page);
  await page.goto("/hr/recruitment/app?tab=offer");
  await expect(page.getByLabel("Ngày bắt đầu", { exact: true })).toHaveAttribute("min", "2030-01-01");
  await terms(page);
  await page.getByLabel("Hạn trả lời", { exact: true }).fill("2030-01-03T09:00");
  await page.getByRole("button", { name: "Gửi offer", exact: true }).click();
  await expect(page.getByRole("alert").filter({ hasText: "trước ngày bắt đầu" })).toBeVisible();
  expect(writes).toHaveLength(0);
  await page.getByLabel("Hạn trả lời", { exact: true }).fill("2030-01-02T16:00");
  await page.getByRole("button", { name: "Gửi offer", exact: true }).click();
  await expect.poll(() => writes.length).toBe(1);
  expect(writes[0].responseDeadline).toBe("2030-01-02T09:00:00.000Z");
});

test("revoke requires confirmation and reason, then reissue preserves version history", async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 1000 });
  const writes = await fixture(page, "OFFER");
  await page.goto("/hr/recruitment/app?tab=offer");
  await page.getByRole("button", { name: "Thu hồi offer", exact: true }).click();
  await page.getByLabel("Lý do thu hồi").fill("Cập nhật mức lương");
  await capture(page, "offer-revoke-desktop");
  await page.getByRole("button", { name: "Xác nhận thu hồi", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Phát hành lại offer" })).toBeVisible();
  await terms(page);
  await page.getByRole("button", { name: "Phát hành lại offer", exact: true }).click();
  await expect.poll(() => writes.length).toBe(2);
  expect(writes[0]).toEqual({ offerId: "offer-1", reason: "Cập nhật mức lương" });
  await expect(page.getByText("Lịch sử phiên bản offer", { exact: true })).toBeVisible();
  await page.getByText("Phiên bản 1 · Đã thu hồi", { exact: true }).click();
  await expect(page.getByText(/Cập nhật mức lương/)).toBeVisible();
  await capture(page, "offer-history-desktop");
});

test("onboarding unlocks only at Vietnam start date", async ({ page }) => {
  const writes = await fixture(page, "HIRED");
  await page.goto("/hr/recruitment/app?tab=offer");
  await expect(page.getByRole("button", { name: "Xác nhận đã đi làm", exact: true })).toBeDisabled();
  await page.clock.fastForward(41 * 3600000 + 1);
  await expect(page.getByRole("button", { name: "Xác nhận đã đi làm", exact: true })).toBeEnabled();
  await page.getByRole("button", { name: "Xác nhận đã đi làm", exact: true }).click();
  await expect.poll(() => writes.length).toBe(1);
});

test("HR corrections send a separate reason and no-show requires a comment", async ({ page }) => {
  const writes = await fixture(page);
  await page.goto("/hr/recruitment/app?tab=interviews");
  await page.getByRole("button", { name: "Sửa kết quả", exact: true }).click();
  await chooseOption(page.getByLabel("Kết quả vòng 1", { exact: true }), "NO_SHOW");
  // UI-02: ghi chú là RichTextEditor (CKEditor nạp động). Chờ editor nạp xong ghi chú cũ rồi mới xoá, tránh đua
  // với setData lúc onReady (nếu xoá quá sớm, nội dung cũ bị nạp lại và NO_SHOW không còn bị coi là thiếu ghi chú).
  const note = page.getByRole("textbox", { name: "Ghi chú vòng 1" });
  await expect(note).toContainText("Nhận xét cũ", { timeout: 60_000 });
  await note.click();
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.press("Delete");
  await page.getByLabel("Lý do chỉnh sửa vòng 1").fill("Sửa nhập nhầm kết quả");
  for (const [name, width] of [["desktop", 1440], ["tablet", 834], ["mobile", 390]] as const) {
    await page.setViewportSize({ width, height: 1000 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await capture(page, `interview-reason-${name}`);
  }
  await page.getByRole("button", { name: "Lưu kết quả", exact: true }).click();
  await expect(page.getByRole("dialog").getByRole("alert")).toContainText("Nhập nhận xét");
  expect(writes).toHaveLength(0);
  await note.fill("Ứng viên không tham dự");
  await page.getByRole("button", { name: "Lưu kết quả", exact: true }).click();
  await expect.poll(() => writes.length).toBe(1);
  expect(writes[0]).toMatchObject({ result: "NO_SHOW", reason: "Sửa nhập nhầm kết quả", note: "<p>Ứng viên không tham dự</p>" });
});

test("legacy result can be reset with a reason before arranging a valid schedule", async ({ page }) => {
  const writes = await fixture(page, "INTERVIEW", "PASS", false);
  await page.goto("/hr/recruitment/app?tab=interviews");
  await page.getByRole("button", { name: "Sửa kết quả", exact: true }).click();
  await chooseOption(page.getByLabel("Kết quả vòng 1", { exact: true }), "PENDING");
  await page.getByLabel("Lý do chỉnh sửa vòng 1").fill("Đặt lịch đánh giá lại");
  await page.getByRole("button", { name: "Lưu kết quả", exact: true }).click();
  await expect.poll(() => writes.length).toBe(1);
  expect(writes[0]).toMatchObject({ result: "PENDING", reason: "Đặt lịch đánh giá lại" });
});

test("mentor must explain corrections and can record no-show distinctly", async ({ page }) => {
  const writes = await fixture(page, "INTERVIEW", "PASS", true, "MENTOR");
  await page.goto("/mentor/reviews?tab=all");
  await page.getByRole("button", { name: "Sửa đánh giá", exact: true }).click();
  await page.getByText("Không tham dự", { exact: true }).click();
  await page.getByLabel(/Nhận xét chuyên môn/).fill("Ứng viên không tham dự");
  await page.getByRole("button", { name: "Lưu đánh giá", exact: true }).click();
  await expect(page.getByRole("alert").filter({ hasText: "Nhập lý do chỉnh sửa" })).toBeVisible();
  expect(writes).toHaveLength(0);
  await page.getByLabel("Lý do chỉnh sửa vòng 1").fill("Đối chiếu lại lịch tham dự");
  await capture(page, "mentor-no-show");
  await page.getByRole("button", { name: "Lưu đánh giá", exact: true }).click();
  await expect.poll(() => writes.length).toBe(1);
  expect(writes[0]).toMatchObject({ result: "NO_SHOW", reason: "Đối chiếu lại lịch tham dự" });
});

test("candidate sees a revoked offer and reason without response actions", async ({ page }) => {
  const user = { id: "candidate", role: "CANDIDATE", fullName: "Ứng viên", mustChangePassword: false };
  await page.addInitScript(user => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test", user }, version: 0 })), user);
  await page.route("**/api/v1/**", route => {
    const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,OPTIONS" };
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers });
    const path = new URL(route.request().url()).pathname;
    let json: unknown = {};
    if (path.endsWith("/auth/me")) json = user;
    if (path.endsWith("/me/offers/old")) json = { id: "old", applicationId: "app", version: 1, status: "REVOKED", position: "Java Developer", salary: 12000000, startDate: "2030-01-03", workLocation: "Hà Nội", responseDeadline: "2030-01-02T00:00:00Z", revokeReason: "Cập nhật điều khoản", createdAt: time };
    if (path.endsWith("/me/applications/app")) json = { id: "app", jobId: "job", jobTitle: "Java Developer", companyName: "Rikkei", status: "INTERVIEW", createdAt: time, history: [] };
    return route.fulfill({ headers, json });
  });
  await page.goto("/candidate/offers/old");
  await expect(page.getByText("Đã thu hồi", { exact: true })).toBeVisible();
  await expect(page.getByText(/Lý do thu hồi: Cập nhật điều khoản/)).toBeVisible();
  await expect(page.getByRole("button", { name: "Nhận offer", exact: true })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Từ chối offer", exact: true })).toHaveCount(0);
  await capture(page, "candidate-revoked-offer");
});
