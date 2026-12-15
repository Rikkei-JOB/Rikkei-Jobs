import { test, expect, type Page } from "@playwright/test";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";
import { chooseOption } from "./select-menu";
import type { InterviewRound } from "../src/interface/hr-application";

// UI-02: ô "Ghi chú vòng N" giờ là RichTextEditor (contenteditable) nên không dùng .fill() như textarea.
async function fillNote(page: Page, roundNo: number, text: string) {
  const editor = page.getByRole("textbox", { name: `Ghi chú vòng ${roundNo}` });
  await expect(editor).toBeVisible({ timeout: 60_000 });
  await editor.click();
  await page.keyboard.type(text);
}

const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,PUT,OPTIONS" };
const pending: InterviewRound = { id: "round-a", applicationId: "app-rounds", roundNo: 1, name: "Phỏng vấn kỹ thuật", interviewerEmail: "mentor@example.test", result: "PENDING", score: null, note: null, scheduledAt: null, createdAt: "2026-12-01T00:00:00Z", slots: [], schedule: null };
const endedSchedule = { id: "ended", roundId: pending.id, slotId: "ended-slot", startAt: "2026-12-01T00:00:00Z", endAt: "2026-12-01T01:00:00Z", status: "SCHEDULED" as const, meetUrl: null };
async function fixtures(page: Page, role = "HR", failSave: boolean | "uncertain" = false, override: Partial<InterviewRound> = {}) {
  const user = { id: "viewer", role, fullName: "Người kiểm thử", email: "hr@example.test", companyId: role === "HR" ? "company" : null, mustChangePassword: false };
  await page.addInitScript(user => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })), user);
  let saved: unknown;
  let round = { ...pending, schedule: endedSchedule, ...override };
  await page.route("**/api/v1/**", async route => {
    const req = route.request(), path = new URL(req.url()).pathname;
    const json = (body: unknown, status = 200) => route.fulfill({ headers: cors, status, json: body });
    if (req.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    if (path.endsWith("/auth/me")) return json(user);
    if (path.endsWith("/rounds/round-a") && req.method() !== "GET") {
      saved = req.postDataJSON();
      if (failSave === true) return json({ message: "Chưa lưu được kết quả." }, 503);
      round = { ...round, ...req.postDataJSON() };
      if (failSave === "uncertain") return route.abort("failed");
      return json(round);
    }
    if (path.endsWith("/applications/app-rounds")) return json({ id: "app-rounds", jobId: "job", jobTitle: "Java Developer", companyId: "company", companyName: "Rikkei Software", candidate: { userId: "candidate", fullName: "Nguyễn Văn An", email: null }, status: "INTERVIEW", createdAt: pending.createdAt, updatedAt: pending.createdAt, cvId: "cv", cvSnapshotUrl: "cv", coverLetter: null, match: null, matchStatus: "UNAVAILABLE", rounds: [round, { ...pending, id: "round-b", roundNo: 2, name: "Trao đổi văn hoá", schedule: { id: "schedule", status: "SCHEDULED", startAt: "2030-01-05T02:00:00Z", endAt: "2030-01-05T03:00:00Z" } }, { ...pending, id: "round-c", roundNo: 3, name: "Tổng kết", result: "PASS", score: 85, note: "Ghi chú chi tiết ".repeat(30) }], roundRevisions: [], history: [], allowedTransitions: [], offer: null });
    return json({ items: [], total: 0 });
  });
  return { saved: () => saved };
}

test("rounds start compact and result is chosen explicitly in its own dialog", async ({ page }) => {
  const state = await fixtures(page);
  await page.goto("/hr/recruitment/app-rounds?tab=interviews");
  await expect(page.getByText("Chờ đánh giá", { exact: true })).toBeVisible();
  await expect(page.getByText("Đã xếp lịch", { exact: true })).toBeVisible();
  await expect(page.getByText("Đạt · 85/100", { exact: true })).toHaveCount(0);
  await expect(page.getByText("Đạt", { exact: true })).toBeVisible();
  await expect(page.getByLabel("Điểm vòng 1")).toHaveCount(0);
  await expect(page.getByLabel("Bắt đầu khung 1")).toHaveCount(0);
  const trigger = page.getByRole("button", { name: "Cập nhật kết quả", exact: true }).first();
  await trigger.click();
  await expect(page.getByRole("button", { name: "Lưu kết quả", exact: true })).toBeDisabled();
  await chooseOption(page.getByLabel("Kết quả vòng 1"), "PASS");
  await expect(page.getByLabel("Điểm vòng 1")).toHaveCount(0);
  await fillNote(page, 1, "Nắm chắc kiến thức Java.");
  await page.getByRole("button", { name: "Lưu kết quả", exact: true }).click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  expect(state.saved()).toEqual({ result: "PASS", note: "<p>Nắm chắc kiến thức Java.</p>" });
  await expect(page.getByRole("button", { name: "Sửa kết quả", exact: true }).first()).toBeFocused();
});

test("result failure keeps input and Escape restores focus", async ({ page }) => {
  await fixtures(page, "HR", true);
  await page.goto("/hr/recruitment/app-rounds?tab=interviews");
  const trigger = page.getByRole("button", { name: "Cập nhật kết quả", exact: true }).first();
  await trigger.click(); await chooseOption(page.getByLabel("Kết quả vòng 1"), "FAIL");
  await fillNote(page, 1, "Cần ôn tập thêm.");
  await page.getByRole("button", { name: "Lưu kết quả", exact: true }).click();
  await expect(page.getByRole("dialog").getByRole("alert")).toHaveText("Chưa lưu được kết quả.");
  await expect(page.getByRole("textbox", { name: "Ghi chú vòng 1" })).toContainText("Cần ôn tập thêm.");
  await page.keyboard.press("Escape"); await expect(trigger).toBeFocused();
});

test("staff can read summaries and details without editing actions", async ({ page }) => {
  await fixtures(page, "STAFF", false, { schedule: null });
  await page.goto("/staff/applications/app-rounds");
  await expect(page.getByText("Chờ đặt lịch", { exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Cập nhật kết quả", exact: true })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Đề xuất lịch", exact: true })).toHaveCount(0);
  const completed = page.getByRole("article").last();
  await expect(completed.getByText(/Ghi chú chi tiết/)).toBeHidden();
  await completed.getByText("Xem chi tiết", { exact: true }).click();
  await expect(completed.getByText(/Ghi chú chi tiết/)).toBeVisible();
});

const schedule = { id: "schedule-a", roundId: "round-a", slotId: "slot-a", startAt: "2030-01-05T02:00:00Z", endAt: "2030-01-05T03:00:00Z", meetUrl: null };
for (const state of [
  { label: "Chờ ứng viên chọn giờ", round: { schedule: null, slots: [{ id: "slot-a", roundId: "round-a", proposalId: "proposal-a", startAt: schedule.startAt, endAt: schedule.endAt, status: "OPEN" as const }] } },
  { label: "Chờ đánh giá", round: { schedule: { ...endedSchedule, status: "DONE" as const } } },
  { label: "Lịch đã huỷ", round: { scheduledAt: schedule.startAt, schedule: { ...schedule, status: "CANCELLED" as const } } },
]) {
  test(`summary distinguishes ${state.label}`, async ({ page }) => {
    await fixtures(page, "HR", false, state.round);
    await page.goto("/hr/recruitment/app-rounds?tab=interviews");
    await expect(page.getByRole("article").first().getByText(state.label, { exact: true })).toBeVisible();
  });
}

for (const action of ["result", "schedule"]) {
  test(`${action} submission prevents duplicate saves and dismissal while pending`, async ({ page }) => {
    await fixtures(page, "HR", false, { schedule: action === "schedule" ? null : endedSchedule });
    let release!: () => void, posts = 0;
    const hold = new Promise<void>(resolve => { release = resolve; });
    await page.route(action === "result" ? "**/rounds/round-a" : "**/rounds/round-a/slots", async route => {
      if (route.request().method() === "OPTIONS") return route.fallback();
      posts++; await hold; return route.fallback();
    });
    await page.goto("/hr/recruitment/app-rounds?tab=interviews");
    await page.getByRole("button", { name: action === "result" ? "Cập nhật kết quả" : "Đề xuất lịch", exact: true }).first().click();
    if (action === "result") await chooseOption(page.getByLabel("Kết quả vòng 1"), "PASS");
    else {
      await page.getByLabel("Ngày phỏng vấn khung 1").fill("2030-01-01");
      await page.getByLabel("Giờ bắt đầu khung 1").fill("09:00");
    }
    await page.getByRole("button", { name: action === "result" ? "Lưu kết quả" : "Lưu thay đổi", exact: true }).click();
    await expect.poll(() => posts).toBe(1);
    await expect(page.getByRole("dialog").getByRole("button", { name: "Đóng", exact: true })).toBeDisabled();
    await page.keyboard.press("Escape"); await expect(page.getByRole("dialog")).toBeVisible();
    release(); await expect(page.getByRole("dialog")).toHaveCount(0); expect(posts).toBe(1);
  });
}

for (const viewport of [{ name: "desktop", width: 1440, height: 1000 }, { name: "tablet", width: 834, height: 1112 }, { name: "mobile", width: 390, height: 844 }]) {
  test(`scheduling is separate and contained on ${viewport.name}`, async ({ page }) => {
    await fixtures(page, "HR", false, { schedule: null }); await page.setViewportSize(viewport);
    await page.goto("/hr/recruitment/app-rounds?tab=interviews");
    await expect(page.getByRole("button", { name: "Đề xuất lịch", exact: true })).toBeVisible();
    await page.screenshot({ path: `../.playwright-mcp/interview-rounds-${viewport.name}.png`, fullPage: true });
    await page.getByRole("button", { name: "Đề xuất lịch", exact: true }).click();
    const dialog = page.getByRole("dialog");
    await expect(dialog.getByLabel("Ngày phỏng vấn khung 1")).toBeVisible();
    await expect(dialog.getByLabel("Điểm vòng 1")).toHaveCount(0);
    const box = await dialog.boundingBox();
    expect(box!.x).toBeGreaterThanOrEqual(0); expect(box!.width).toBeLessThanOrEqual(viewport.width);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: `../.playwright-mcp/interview-scheduling-${viewport.name}.png` });
    await page.keyboard.press("Escape");
    await expect(page.getByRole("button", { name: "Đề xuất lịch", exact: true })).toBeFocused();
    await page.getByRole("button", { name: "Cập nhật kết quả", exact: true }).first().click();
    await expect(dialog.getByLabel("Kết quả vòng 1")).toContainText("Chờ kết quả");
    await expect(dialog.getByLabel("Kết quả vòng 1")).toBeDisabled();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: `../.playwright-mcp/interview-result-${viewport.name}.png` });
  });
}

test("uncertain save reconciles result and note while preserving legacy score", async ({ page }) => {
  const state = await fixtures(page, "HR", "uncertain", { result: "PASS", score: 85 });
  await page.goto("/hr/recruitment/app-rounds?tab=interviews");
  await page.getByRole("button", { name: "Sửa kết quả", exact: true }).first().click();
  await chooseOption(page.getByLabel("Kết quả vòng 1"), "FAIL");
  await fillNote(page, 1, "Cần cải thiện");
  await page.getByLabel("Lý do chỉnh sửa vòng 1").fill("Hiệu chỉnh đánh giá");
  await page.getByRole("button", { name: "Lưu kết quả", exact: true }).click();
  await expect(page.getByText(/Chưa rõ kết quả/)).toBeVisible();
  await expect(page.getByRole("button", { name: "Lưu kết quả", exact: true })).toBeDisabled();
  await page.getByRole("button", { name: "Kiểm tra lại kết quả", exact: true }).click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.getByText("Không đạt", { exact: true })).toBeVisible();
  expect(state.saved()).toEqual({ result: "FAIL", note: "<p>Cần cải thiện</p>", reason: "Hiệu chỉnh đánh giá" });
});

for (const [label, width, height] of [["desktop", 1440, 1000], ["tablet", 768, 1024], ["mobile", 360, 780]] as const) {
  test(`result editor fits ${label} without score`, async ({ page }) => {
    await fixtures(page); await page.setViewportSize({ width, height });
    await page.goto("/hr/recruitment/app-rounds?tab=interviews");
    await page.getByRole("button", { name: "Cập nhật kết quả", exact: true }).first().click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await expect(page.getByLabel("Điểm vòng 1")).toHaveCount(0);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    const dir = resolve(__dirname, "../../docs/design/jd-applications"); mkdirSync(dir, { recursive: true });
    await page.screenshot({ path: resolve(dir, `result-${label}.png`), fullPage: true });
  });
}
