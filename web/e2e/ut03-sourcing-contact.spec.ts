import { test, expect, type Page } from "@playwright/test";
import { contactFixtures, candidateId, jobId } from "./ut03-fixtures";
import path from "node:path";
import { mkdir } from "node:fs/promises";

async function sourcing(page: Page, allowed = false) {
  const state = await contactFixtures(page, "HR", allowed);
  const calls = { status: 0, contact: 0, mutations: 0 };
  page.on("request", request => {
    if (request.method() === "OPTIONS") return;
    if (request.url().endsWith("/contact-access")) calls.status++;
    if (request.url().endsWith("/contact")) calls.contact++;
    if (/\/(invite|shortlist)\//.test(request.url()) && request.method() !== "GET") calls.mutations++;
  });
  const card = { userId: candidateId, fullName: "Ứng viên UT-03", headline: "Java Backend", matchScore: 78,
    met: [], missing: [], shortlisted: true, invited: false, applied: false, invitable: true, invitableReason: null };
  await page.route(`**/api/v1/jobs/${jobId}`, route => route.fulfill({ json: { id: jobId, title: "Java Developer", status: "APPROVED" } }));
  await page.route(`**/api/v1/jobs/${jobId}/candidates**`, route => route.fulfill({ json: { items: [card], total: 1, page: 1, size: 20 } }));
  await page.route(`**/api/v1/jobs/${jobId}/shortlist**`, route => route.fulfill({ json: { items: [card], total: 1, page: 1, size: 20 } }));
  await page.route("**/api/v1/skills", route => route.fulfill({ json: [] }));
  await page.route("**/api/v1/companies/me/jobs/application-stats", route => route.fulfill({ json: { items: [] } }));
  await page.goto(`/hr/jobs/${jobId}/candidates`);
  await expect(page.getByTestId("candidate-name")).toBeVisible();
  return { state, calls };
}

const openContact = (page: Page) => page.getByRole("button", { name: "Liên hệ", exact: true }).click();
const dialog = (page: Page) => page.getByRole("dialog", { name: "Liên hệ · Ứng viên UT-03", exact: true });

test("opens contact from suggested and shortlist without revealing", async ({ page }) => {
  const { calls } = await sourcing(page);
  expect(calls).toEqual({ status: 0, contact: 0, mutations: 0 });
  for (const tab of ["Gợi ý", "Quan tâm"]) {
    await page.getByRole("tab", { name: new RegExp(tab) }).click();
    await openContact(page);
    await expect(dialog(page)).toContainText("Java Developer");
    await expect(dialog(page).getByRole("button", { name: "Xin mở liên hệ", exact: true })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(dialog(page)).toHaveCount(0);
    await expect(page.getByRole("button", { name: "Liên hệ", exact: true })).toBeFocused();
  }
  expect(calls).toEqual({ status: 2, contact: 0, mutations: 0 });
});

test("requests using the current JD, refreshes approval and reveals explicitly", async ({ page }) => {
  const { state, calls } = await sourcing(page);
  await openContact(page);
  await page.getByRole("button", { name: "Xin mở liên hệ", exact: true }).click();
  await expect(page.getByLabel("JD liên quan")).toHaveCount(0);
  await page.getByLabel("Lý do xin mở liên hệ").fill("  Cần trao đổi vị trí Java  ");
  const request = page.waitForRequest(r => r.url().endsWith("/contact-requests") && r.method() === "POST");
  await page.getByRole("button", { name: "Gửi yêu cầu", exact: true }).click();
  expect((await request).postDataJSON()).toEqual({ jobId, reason: "Cần trao đổi vị trí Java" });
  await expect(dialog(page)).toContainText("Đang chờ STAFF duyệt");
  expect(calls.contact).toBe(0);
  state.allowed = true; state.status = "APPROVED";
  await page.getByRole("button", { name: "Kiểm tra trạng thái" }).click();
  await page.getByRole("button", { name: "Xem liên hệ", exact: true }).click();
  await expect(dialog(page)).toContainText("contact-only@example.test");
  expect(state.views).toBe(1);
});

test("nested Escape restores focus and closes only the request dialog", async ({ page }) => {
  await sourcing(page);
  await page.getByRole("button", { name: "Liên hệ", exact: true }).focus();
  await page.keyboard.press("Enter");
  const requestButton = page.getByRole("button", { name: "Xin mở liên hệ", exact: true });
  await requestButton.click();
  await expect(page.getByLabel("Lý do xin mở liên hệ")).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(page.getByLabel("Lý do xin mở liên hệ")).toHaveCount(0);
  await expect(dialog(page)).toBeVisible();
  await expect(requestButton).toBeFocused();
  await page.keyboard.press("Escape");
  await expect(page.getByRole("button", { name: "Liên hệ", exact: true })).toBeFocused();
});

test("explicit refresh reads new contact and reopening clears it", async ({ page }) => {
  const { calls } = await sourcing(page, true);
  let email = "first@example.test";
  await page.route(`**/candidates/${candidateId}/contact`, route => route.fulfill({ json: { email, phone: "0901234567" } }));
  await openContact(page);
  await page.getByRole("button", { name: "Xem liên hệ", exact: true }).click();
  await expect(dialog(page)).toContainText(email);
  email = "updated@example.test";
  await page.getByRole("button", { name: "Xem lại", exact: true }).click();
  await expect(dialog(page)).toContainText(email);
  expect(calls.contact).toBe(2);
  expect(await page.evaluate(() => JSON.stringify(localStorage))).not.toContain(email);
  await page.keyboard.press("Escape");
  await openContact(page);
  await expect(dialog(page).getByRole("button", { name: "Xem liên hệ", exact: true })).toBeVisible();
  await expect(dialog(page)).not.toContainText(email);
  expect(calls.contact).toBe(2);
});

test("late reveal after closing cannot fill a reopened panel", async ({ page }) => {
  await sourcing(page, true);
  let release!: () => void;
  const held = new Promise<void>(resolve => { release = resolve; });
  await page.route(`**/candidates/${candidateId}/contact`, async route => {
    await held;
    await route.fulfill({ json: { email: "stale@example.test", phone: null } });
  });
  await openContact(page);
  const started = page.waitForRequest(r => r.url().endsWith("/contact"));
  await page.getByRole("button", { name: "Xem liên hệ", exact: true }).click();
  await started;
  await page.keyboard.press("Escape");
  await openContact(page);
  release();
  await expect(dialog(page).getByRole("button", { name: "Xem liên hệ", exact: true })).toBeVisible();
  await expect(page.getByText("stale@example.test")).toHaveCount(0);
});

test("double clicks do not duplicate reads and network failures do not retry", async ({ page }) => {
  const { calls } = await sourcing(page, true);
  let release!: () => void;
  const held = new Promise<void>(resolve => { release = resolve; });
  await page.route(`**/candidates/${candidateId}/contact`, async route => { await held; await route.abort("failed"); });
  await openContact(page);
  await page.getByRole("button", { name: "Xem liên hệ", exact: true }).dblclick();
  await expect(page.getByRole("button", { name: "Đang lấy liên hệ…" })).toBeDisabled();
  expect(calls.contact).toBe(1);
  release();
  await expect(dialog(page).getByRole("alert")).toBeVisible();
  await expect(page.getByRole("button", { name: "Xem liên hệ", exact: true })).toBeEnabled();
  expect(calls.contact).toBe(1);
});

for (const code of [403, 503]) {
  test(`reveal ${code} clears contact without automatic replay`, async ({ page }) => {
    const { calls } = await sourcing(page, true);
    await openContact(page);
    await page.getByRole("button", { name: "Xem liên hệ", exact: true }).click();
    await expect(dialog(page)).toContainText("contact-only@example.test");
    await page.route(`**/candidates/${candidateId}/contact`, route => route.fulfill({ status: code, json: { code: code === 403 ? "CONTACT_LOCKED" : "PROFILE_UNAVAILABLE", message: "Không lấy được liên hệ" } }));
    await page.getByRole("button", { name: "Xem lại", exact: true }).click();
    await expect(dialog(page).getByRole("alert")).toContainText("Không lấy được liên hệ");
    await expect(dialog(page)).not.toContainText("contact-only@example.test");
    expect(calls.contact).toBe(2);
  });
}

test("rejected requests can be sent again and status errors only retry metadata", async ({ page }) => {
  const { state, calls } = await sourcing(page);
  state.status = "REJECTED";
  await openContact(page);
  await expect(dialog(page)).toContainText("Chưa phù hợp");
  await page.getByRole("button", { name: "Xin mở liên hệ", exact: true }).click();
  await page.getByLabel("Lý do xin mở liên hệ").fill("Bổ sung nhu cầu tuyển dụng");
  await page.getByRole("button", { name: "Gửi yêu cầu", exact: true }).click();
  await expect(dialog(page)).toContainText("Đang chờ STAFF duyệt");
  await page.keyboard.press("Escape");
  await page.route(`**/candidates/${candidateId}/contact-access`, route => route.fulfill({ status: 503, json: { code: "UNAVAILABLE", message: "Chưa tải được quyền" } }));
  await openContact(page);
  await expect(dialog(page).getByRole("alert")).toContainText("Chưa tải được quyền");
  await page.getByRole("button", { name: "Thử lại", exact: true }).click();
  await expect.poll(() => calls.status).toBeGreaterThan(3);
  expect(calls.contact).toBe(0);
});

test("session change discards an in-flight response and the selected dialog", async ({ page }) => {
  await sourcing(page, true);
  let release!: () => void;
  const held = new Promise<void>(resolve => { release = resolve; });
  await page.route(`**/candidates/${candidateId}/contact`, async route => { await held; await route.fulfill({ json: { email: "old-session@example.test", phone: null } }); });
  await openContact(page);
  const started = page.waitForRequest(r => r.url().endsWith("/contact"));
  await page.getByRole("button", { name: "Xem liên hệ", exact: true }).click();
  await started;
  await page.evaluate(() => {
    const saved = JSON.parse(localStorage.getItem("rikkei-jobs-auth")!);
    saved.state.token = "new-token";
    saved.state.user.companyId = "50000000-0000-0000-0000-000000000099";
    localStorage.setItem("rikkei-jobs-auth", JSON.stringify(saved));
    window.dispatchEvent(new StorageEvent("storage", { key: "rikkei-jobs-auth", storageArea: localStorage }));
  });
  await expect(dialog(page)).toHaveCount(0);
  release();
  await openContact(page);
  await expect(dialog(page).getByRole("button", { name: "Xem liên hệ", exact: true })).toBeVisible();
  await expect(page.getByText("old-session@example.test")).toHaveCount(0);
});

test("browser navigation drops revealed contact", async ({ page }) => {
  await sourcing(page, true);
  await page.goto(`/hr/jobs/${jobId}/candidates?visit=2`);
  await openContact(page);
  await page.getByRole("button", { name: "Xem liên hệ", exact: true }).click();
  await expect(dialog(page)).toContainText("contact-only@example.test");
  await page.goBack();
  // A query-only navigation is still the same JD context; leaving the page must unmount the panel.
  await page.goto("/hr/jobs");
  await page.goto(`/hr/jobs/${jobId}/candidates`);
  await openContact(page);
  await expect(dialog(page).getByRole("button", { name: "Xem liên hệ", exact: true })).toBeVisible();
  await expect(dialog(page)).not.toContainText("contact-only@example.test");
});

test("previous filter cards cannot open contact while new results are pending", async ({ page }) => {
  await sourcing(page, true);
  let release!: () => void;
  const held = new Promise<void>(resolve => { release = resolve; });
  await page.route(`**/api/v1/jobs/${jobId}/candidates**`, async route => {
    await held;
    await route.fulfill({ json: { items: [], total: 0, page: 1, size: 20 } });
  });
  const requested = page.waitForRequest(r => r.url().includes("/candidates?") && r.url().includes("q="));
  await page.getByTestId("candidate-query").fill("Không có ứng viên");
  await expect(page.getByRole("button", { name: "Liên hệ", exact: true })).toBeDisabled();
  await requested;
  await expect(page.getByRole("button", { name: "Liên hệ", exact: true })).toBeDisabled();
  release();
  await expect(page.getByTestId("candidate-name")).toHaveCount(0);
  await expect(dialog(page)).toHaveCount(0);
});

test("closing restores the contact trigger even when activation did not focus it", async ({ page }) => {
  await sourcing(page);
  await page.getByRole("button", { name: "Liên hệ", exact: true }).evaluate(button => {
    if (document.activeElement instanceof HTMLElement) document.activeElement.blur();
    button.dispatchEvent(new MouseEvent("click", { bubbles: true }));
  });
  await expect(dialog(page).getByRole("button", { name: "Xin mở liên hệ", exact: true })).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(page.getByRole("button", { name: "Liên hệ", exact: true })).toBeFocused();
});

test("sourcing request through staff approval to candidate access history", async ({ page, browser }) => {
  const { state } = await sourcing(page);
  await openContact(page);
  await page.getByRole("button", { name: "Xin mở liên hệ", exact: true }).click();
  await page.getByLabel("Lý do xin mở liên hệ").fill("Cần trao đổi vị trí Java");
  await page.getByRole("button", { name: "Gửi yêu cầu", exact: true }).click();
  await expect(dialog(page)).toContainText("Đang chờ STAFF duyệt");
  const staffContext = await browser.newContext();
  const staffPage = await staffContext.newPage();
  await contactFixtures(staffPage, "STAFF", false, state);
  await staffPage.goto("/staff/contact-requests");
  await staffPage.locator("#staff-content").getByRole("button", { name: "Duyệt", exact: true }).click();
  await expect.poll(() => state.allowed).toBe(true);
  await staffContext.close();
  await page.getByRole("button", { name: "Kiểm tra trạng thái" }).click();
  await page.keyboard.press("Escape");
  await openContact(page);
  await page.getByRole("button", { name: "Xem liên hệ", exact: true }).click();
  await expect(dialog(page)).toContainText("contact-only@example.test");
  await page.getByRole("button", { name: "Xem lại", exact: true }).click();
  await expect.poll(() => state.views).toBe(2);
  const candidateContext = await browser.newContext();
  const candidatePage = await candidateContext.newPage();
  await contactFixtures(candidatePage, "CANDIDATE", false, state);
  expect(state.logs).toHaveLength(2);
  expect(state.logs?.every(log => log.companyId === "50000000-0000-0000-0000-000000000003" && log.userId === candidateId)).toBe(true);
  await candidatePage.route("**/api/v1/me/contact-access-logs**", route => route.fulfill({ json: { items: state.logs, total: state.logs?.length ?? 0, page: 1, size: 20 } }));
  await candidatePage.goto("/candidate/contact-access-logs");
  await expect(candidatePage.getByRole("heading", { name: "Công ty đã xem liên hệ", exact: true })).toBeVisible();
  await expect(candidatePage.getByText("Công ty A", { exact: true })).toBeVisible();
  await expect(candidatePage.getByText("Yêu cầu được duyệt", { exact: true })).toHaveCount(2);
  await candidateContext.close();
});

for (const width of [1440, 768, 390]) {
  test(`contact dialogs fit ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 900 });
    const { state } = await sourcing(page);
    const output = path.resolve("../docs/api/screenshots/ut03/sourcing");
    await mkdir(output, { recursive: true });
    await openContact(page);
    async function capture(name: string) {
      await page.evaluate(() => document.fonts.ready);
      await expect(dialog(page)).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      await page.screenshot({ path: path.join(output, `${width}-${name}.png`), animations: "disabled" });
    }
    await expect(page.getByRole("button", { name: "Xin mở liên hệ", exact: true })).toBeVisible();
    await capture("locked");
    await page.getByRole("button", { name: "Xin mở liên hệ", exact: true }).click();
    await page.getByLabel("Lý do xin mở liên hệ").fill("Nhu cầu tuyển dụng ".repeat(30));
    await expect(page.getByRole("button", { name: "Gửi yêu cầu", exact: true })).toBeInViewport();
    await page.screenshot({ path: path.join(output, `${width}-request.png`), animations: "disabled" });
    await page.getByRole("button", { name: "Gửi yêu cầu", exact: true }).click();
    await expect(dialog(page)).toContainText("Đang chờ STAFF duyệt");
    await capture("pending");
    state.allowed = true; state.status = "APPROVED";
    await page.getByRole("button", { name: "Kiểm tra trạng thái" }).click();
    await expect(page.getByRole("button", { name: "Xem liên hệ", exact: true })).toBeVisible();
    await capture("eligible");
    await page.getByRole("button", { name: "Xem liên hệ", exact: true }).click();
    await expect(dialog(page)).toContainText("contact-only@example.test");
    await capture("revealed");
  });
}
