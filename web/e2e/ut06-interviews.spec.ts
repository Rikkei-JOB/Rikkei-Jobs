import { test, expect, type Page } from "@playwright/test";
import { chooseOption } from "./select-menu";
test.use({ timezoneId: "America/New_York" });
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,OPTIONS" };
async function auth(page: Page, role: "HR" | "CANDIDATE") {
  await page.addInitScript(role => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user: { id: "candidate", fullName: "Test", email: "a@test.local", role, companyId: role === "HR" ? "company" : null, mustChangePassword: false } }, version: 0 })), role);
  await page.route("**/api/v1/auth/me", route => route.fulfill({ headers: cors, json: { id: "candidate", fullName: "Test", email: "a@test.local", role, companyId: role === "HR" ? "company" : null, mustChangePassword: false } }));
}
const slot = { id: "slot", roundId: "round", proposalId: "proposal", startAt: "2030-01-01T02:00:00Z", endAt: "2030-01-01T02:30:00Z", status: "OPEN" };
const schedule = { id: "schedule", roundId: "round", slotId: "slot", startAt: slot.startAt, endAt: slot.endAt, meetUrl: "https://meet.test/room", status: "SCHEDULED" };
test("Ứng viên chọn giờ và vào phòng, gửi một yêu cầu", async ({ page }) => {
  await auth(page, "CANDIDATE"); let picked = false, posts = 0;
  await page.route("**/api/v1/**", async route => {
    const path = new URL(route.request().url()).pathname;
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    if (path.endsWith("/pick")) { posts++; picked = true; return route.fulfill({ headers: cors, json: schedule }); }
    if (path.endsWith("/me/interviews")) return route.fulfill({ headers: cors, json: { items: [{ roundId: "round", roundName: "Kỹ thuật", jobTitle: "Java", companyName: "Rikkei", interviewerEmail: "hr@test.local", slots: picked ? [] : [slot], schedule: picked ? schedule : null }], total: 1, page: 1, size: 100 } });
    return path.endsWith("/auth/me") ? route.fallback() : route.fulfill({ headers: cors, json: {} });
  });
  await page.goto("/candidate/interviews");
  await page.getByRole("radio").check(); await page.getByRole("button", { name: "Xác nhận khung giờ" }).click();
  await expect(page.getByRole("status").filter({ hasText: "Đã xác nhận khung giờ" })).toBeVisible();
  await expect(page.getByRole("tab", { name: /Sắp diễn ra/ })).toHaveAttribute("aria-selected", "true");
  await expect(page.getByRole("heading", { name: "Kỹ thuật", exact: true })).toBeFocused();
  await expect(page.getByRole("link", { name: "Vào phòng phỏng vấn" })).toHaveAttribute("href", "https://meet.test/room");
  await expect(page.getByText(/09:00/)).toBeVisible(); expect(posts).toBe(1);
  await page.screenshot({ path: "../docs/screenshots/UT-06/ut06-candidate.png", fullPage: true });
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(page.getByRole("link", { name: "Vào phòng phỏng vấn" })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await page.screenshot({ path: "../docs/screenshots/UT-06/ut06-candidate-mobile.png", fullPage: true });
});
test("Khung bị huỷ trả 409 thì tải lại lời mời và báo lỗi", async ({ page }) => {
  await auth(page, "CANDIDATE"); let conflict = false;
  await page.route("**/api/v1/**", route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith("/pick")) { conflict = true; return route.fulfill({ status: 409, headers: cors, json: { code: "CONFLICT", message: "Khung giờ không còn khả dụng." } }); }
    if (path.endsWith("/me/interviews")) return route.fulfill({ headers: cors, json: { items: [{ roundId: "round", roundName: "Kỹ thuật", jobTitle: "Java", companyName: "Rikkei", interviewerEmail: "hr@test.local", slots: conflict ? [] : [slot], schedule: null }], total: 1, page: 1, size: 100 } });
    return path.endsWith("/auth/me") ? route.fallback() : route.fulfill({ headers: cors, json: {} });
  });
  await page.goto("/candidate/interviews"); await page.getByRole("radio").check(); await page.getByRole("button", { name: "Xác nhận khung giờ" }).click();
  await expect(page.getByRole("alert").filter({ hasText: "khả dụng" })).toBeVisible(); await expect(page.getByRole("radio")).toHaveCount(0);
  await expect(page.getByRole("tab", { name: /Cần xử lý/ })).toHaveAttribute("aria-selected", "true");
});
test("HR đề xuất 1–5 khung, validation và gửi giờ +07", async ({ page }) => {
  await auth(page, "HR"); let sent: { startAt: string; endAt: string }[] = [];
  await page.route("**/api/v1/**", route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith("/rounds/round/slots")) { sent = route.request().postDataJSON().slots; return route.fulfill({ status: 200, headers: cors, json: { proposalId: "proposal", roundId: "round", slots: [slot] } }); }
    if (path.endsWith("/companies/me/interviewers")) return route.fulfill({ headers: cors, json: [] });
    if (path.endsWith("/applications/app")) return route.fulfill({ headers: cors, json: { id: "app", jobId: "job", companyId: "company", companyName: "Rikkei", jobTitle: "Java", status: "INTERVIEW", candidate: { userId: "candidate", fullName: "Ứng viên", email: "a@test.local" }, cvId: "cv", cvSnapshotUrl: "cv", createdAt: "2026-11-19T00:00:00Z", updatedAt: "2026-11-19T00:00:00Z", rounds: [{ id: "round", roundNo: 1, name: "Kỹ thuật", interviewerEmail: "hr@test.local", result: "PENDING", slots: [], schedule: null }], roundRevisions: [], history: [], allowedTransitions: [], offer: null } });
    return path.endsWith("/auth/me") ? route.fallback() : route.fulfill({ headers: cors, json: {} });
  });
  await page.goto("/hr/recruitment/app?tab=interviews");
  await page.getByRole("button", { name: "Đề xuất lịch", exact: true }).click();
  await page.getByLabel("Ngày phỏng vấn khung 1").fill("2020-01-01"); await page.getByLabel("Giờ bắt đầu khung 1").fill("09:00");
  await page.getByRole("button", { name: "Lưu thay đổi" }).click(); await expect(page.getByRole("alert").filter({ hasText: "tương lai" })).toBeVisible(); expect(sent).toHaveLength(0);
  await page.getByLabel("Ngày phỏng vấn khung 1").fill("2030-01-01"); await chooseOption(page.getByLabel("Thời lượng khung 1"), "30"); await page.getByRole("button", { name: "Lưu thay đổi" }).click();
  await expect.poll(() => sent.length).toBe(1); expect(new Date(sent[0].startAt).toISOString()).toBe("2030-01-01T02:00:00.000Z");
  await page.screenshot({ path: "../docs/screenshots/UT-06/ut06-hr-slots.png", fullPage: true });
});
test("HR được phân công thấy nút vào phòng sau khi lịch được xác nhận", async ({ page }, testInfo) => {
  await auth(page, "HR");
  let confirmed = false;
  await page.route("**/api/v1/**", route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const url = new URL(route.request().url());
    if (url.pathname.endsWith("/companies/me/interviews")) {
      const start = Date.parse(url.searchParams.get("from")!) + 9 * 3600000;
      const items = [
        { name: "Khác người phỏng vấn", email: "other@test.local", status: "SCHEDULED", meetUrl: schedule.meetUrl },
        { name: "Lịch đã hoàn thành", email: "a@test.local", status: "DONE", meetUrl: schedule.meetUrl },
        { name: "Lịch đã huỷ", email: "a@test.local", status: "CANCELLED", meetUrl: schedule.meetUrl },
        { name: "Lịch có link không hợp lệ", email: "a@test.local", status: "SCHEDULED", meetUrl: "javascript:void(0)" },
      ];
      if (confirmed) items.push({ name: "Lịch của HR", email: "A@TEST.LOCAL", status: "SCHEDULED", meetUrl: schedule.meetUrl });
      const calendarItems = items.map(({ name, email, status, meetUrl }, index) => ({
        candidateId: `candidate-${index}`,
        candidateName: name,
        interviewerEmail: email,
        jobTitle: "Java Developer",
        roundName: "Phỏng vấn kỹ thuật",
        schedule: { ...schedule, id: `schedule-${index}`, status, meetUrl, startAt: new Date(start).toISOString(), endAt: new Date(start + 1800000).toISOString() },
      }));
      return route.fulfill({ headers: cors, json: { items: calendarItems, total: calendarItems.length, page: 1, size: 100 } });
    }
    return url.pathname.endsWith("/auth/me") ? route.fallback() : route.fulfill({ headers: cors, json: {} });
  });

  await page.goto("/hr/interviews");
  const join = page.getByRole("link", { name: "Vào phòng phỏng vấn" });
  await expect(page.getByText("Khác người phỏng vấn")).toBeVisible();
  await expect(join).toHaveCount(0);

  confirmed = true;
  await page.reload();
  const assignedCard = page.getByRole("article").filter({ hasText: "Lịch của HR" });
  await expect(assignedCard.getByRole("link", { name: "Vào phòng phỏng vấn" })).toHaveAttribute("href", schedule.meetUrl);
  await expect(join).toHaveCount(1);
  await expect(join).toHaveAttribute("target", "_blank");
  await page.setViewportSize({ width: 1100, height: 844 });
  await expect(join).toHaveCSS("white-space", "normal");
  expect(await join.evaluate(link => {
    const bounds = link.getBoundingClientRect();
    const text = document.createRange();
    text.selectNodeContents(link);
    return Array.from(text.getClientRects()).every(rect =>
      rect.left >= bounds.left && rect.right <= bounds.right);
  })).toBe(true);
  await page.screenshot({ path: testInfo.outputPath("hr-interview-join.png") });

  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole("button", { name: "Danh sách", exact: true }).click();
  await expect(join).toBeVisible();
});

test("HR calendar ignores delayed old week and fetches all pages", async ({ page }) => {
  await auth(page, "HR");
  let firstWeek: string | undefined;
  let releaseOld!: () => void, oldArrived!: () => void, oldFinished!: () => void;
  const hold = new Promise<void>(resolve => { releaseOld = resolve; });
  const arrived = new Promise<void>(resolve => { oldArrived = resolve; });
  const finished = new Promise<void>(resolve => { oldFinished = resolve; });
  await page.route("**/api/v1/**", async route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const url = new URL(route.request().url());
    if (url.pathname.endsWith("/companies/me/interviews")) {
      const pageNo = Number(url.searchParams.get("page") || 1), from = url.searchParams.get("from")!;
      if (!firstWeek) firstWeek = from;
      const old = from === firstWeek;
      if (old) { oldArrived(); await hold; }
      const startAt = new Date(new Date(from).getTime() + 9 * 3600000).toISOString();
      const items = Array.from({ length: pageNo === 1 ? 100 : 1 }, (_, i) => ({ schedule: { ...schedule, id: `${from}-${pageNo}-${i}`, startAt, endAt: new Date(new Date(startAt).getTime() + 1800000).toISOString() }, candidateId: `c${i}`, candidateName: old ? `Old week ${i}` : pageNo === 2 ? "Last candidate" : `New week ${i}`, jobTitle: "Java", roundName: "Technical", interviewerEmail: "hr@test.local" }));
      try { await route.fulfill({ headers: cors, json: { items, total: 101, page: pageNo, size: 100 } }); }
      catch (error) { if (!old) throw error; } // The old request may have been aborted.
      finally { if (old) oldFinished(); }
      return;
    }
    return url.pathname.endsWith("/auth/me") ? route.fallback() : route.fulfill({ headers: cors, json: {} });
  });
  await page.goto("/hr/interviews"); await arrived;
  const oldRange = await page.getByTestId("calendar-range").innerText();
  await page.getByRole("button", { name: "Tuần sau" }).click();
  await expect(page.getByText("Last candidate", { exact: true })).toBeVisible();
  await expect(page.getByTestId("calendar-range")).not.toHaveText(oldRange);
  releaseOld(); await finished;
  await expect(page.getByText("Old week 0", { exact: true })).toHaveCount(0);
  await expect(page.getByText("New week 0", { exact: true })).toBeVisible();
  await expect(page.getByText("Last candidate", { exact: true })).toBeVisible();
  await page.screenshot({ path: "../docs/screenshots/UT-06/ut06-hr-calendar.png", fullPage: false });
});
