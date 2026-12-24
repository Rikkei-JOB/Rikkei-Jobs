import { test, expect, type Page } from "@playwright/test";
import { signIn, userId } from "./ut01-fixtures";

const period = {
  id: "71000000-0000-0000-0000-000000000001", batchId: "IOC-JB-2026-09",
  batchName: "IOC Java Backend 09/2026", groupName: "Nhóm 2",
  topicName: "Hệ thống đặt lịch phòng họp", mentorEmail: "mentor1@rikkeijobs.test",
  startDate: "2026-09-07", endDate: "2026-10-30", finalScore: 8.5,
  acceptedTaskCount: 3, syncedAt: "2026-12-05T01:00:00Z",
};
const profile = { userId, fullName: "Nguyễn Văn An", email: "candidate@example.test",
  program: "IT", classCode: "K1", courseName: "K25", visibility: "PRIVATE" };
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type" };
async function fixtures(page: Page, items: unknown[] = [period], failed = false) {
  await signIn(page);
  let unavailable = failed;
  await page.route("**/api/v1/**", route => {
    const path = new URL(route.request().url()).pathname;
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    if (path.endsWith("/auth/me")) return route.fulfill({ headers: cors, json: {
      id: userId, role: "CANDIDATE", fullName: profile.fullName, email: profile.email,
      companyId: null, mustChangePassword: false,
    } });
    if (path.endsWith("/internships")) return route.fulfill({
      status: unavailable ? 503 : 200, headers: cors,
      json: unavailable ? { code: "UNAVAILABLE", message: "Không thể tải thực tập lúc này" } : items,
    });
    if (path.endsWith("/profiles/me")) return route.fulfill({ headers: cors, json: profile });
    return route.fulfill({ headers: cors, json: [] });
  });
  return () => { unavailable = false; };
}
test("shows IOC source fields, score and accepted task count", async ({ page }) => {
  await fixtures(page); await page.goto("/candidate/profile");
  const block = page.getByRole("region", { name: "Thực tập IOC" });
  await expect(block.getByRole("heading", { name: period.batchName })).toBeVisible();
  for (const value of [period.groupName, period.topicName, period.mentorEmail, "8,5 / 10", "3 task đã nghiệm thu"])
    await expect(block.getByText(value, { exact: true })).toBeVisible();
  await expect(block.getByText(/Đồng bộ gần nhất/)).toBeVisible();
});
test("pending internship is visible with no final score", async ({ page }) => {
  await fixtures(page, [{ ...period, finalScore: null }]); await page.goto("/candidate/profile");
  const block = page.getByRole("region", { name: "Thực tập IOC" });
  await expect(block.getByText("Đang thực tập", { exact: true })).toBeVisible();
  await expect(block.getByText(period.topicName, { exact: true })).toBeVisible();
});
test("empty internship response has a dedicated empty state", async ({ page }) => {
  await fixtures(page, []); await page.goto("/candidate/profile");
  await expect(page.getByText("Bạn chưa có thông tin thực tập IOC", { exact: true })).toBeVisible();
});
test("API error is not an empty state and can retry", async ({ page }) => {
  const recover = await fixtures(page, [period], true); await page.goto("/candidate/profile");
  const block = page.getByRole("region", { name: "Thực tập IOC" });
  await expect(block.getByRole("alert")).toContainText("Không thể tải thực tập lúc này");
  await expect(block.getByText("Bạn chưa có thông tin thực tập IOC")).toHaveCount(0);
  recover(); await block.getByRole("button", { name: "Tải lại thực tập" }).click();
  await expect(block.getByText(period.topicName, { exact: true })).toBeVisible();
});
test("loading state is distinct from empty", async ({ page }) => {
  await fixtures(page);
  let release!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  await page.route("**/profiles/me/internships", async route => {
    await pending; await route.fulfill({ headers: cors, json: [] });
  });
  await page.goto("/candidate/profile");
  await expect(page.getByRole("status", { name: "Đang tải thực tập IOC" })).toBeVisible();
  await expect(page.getByText("Bạn chưa có thông tin thực tập IOC")).toHaveCount(0);
  release();
  await expect(page.getByText("Bạn chưa có thông tin thực tập IOC")).toBeVisible();
});
test("public profile internships are read only", async ({ page }) => {
  await fixtures(page); await page.goto(`/profile/${userId}`);
  const block = page.getByRole("region", { name: "Thực tập IOC" });
  await expect(block.getByText(period.topicName, { exact: true })).toBeVisible();
  await expect(block.getByRole("textbox")).toHaveCount(0);
  await expect(block.getByRole("button", { name: /Sửa|Thêm|Xóa/ })).toHaveCount(0);
});
for (const width of [360, 768, 1440]) {
  test(`IOC block wraps long source fields at ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 1000 });
    await fixtures(page, [{ ...period, topicName: period.topicName.repeat(4),
      mentorEmail: "mentor".repeat(20) + "@rikkeijobs.test" }]);
    await page.goto("/candidate/profile");
    const block = page.getByRole("region", { name: "Thực tập IOC" });
    await expect(block.getByText("3 task đã nghiệm thu")).toBeVisible();
    expect(await block.evaluate(element => element.scrollWidth <= element.clientWidth)).toBe(true);
    await block.screenshot({ path: `../.runtime/tt01-ioc-${width}.png` });
  });
}
