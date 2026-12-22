import { test, expect, type Page } from "@playwright/test";

const main = { id: "main", name: "Trụ sở", address: "123 Đường mới", city: "Hà Nội" };
const daNang = { id: "da-nang", name: "Đà Nẵng", address: "456 Đường mới", city: "Đà Nẵng" };

async function setup(page: Page, mode: "missing" | "no-default" | "retry" | "old" | "stale" | "default") {
  await page.clock.setFixedTime(new Date("2026-12-19T00:00:00Z"));
  const user = { id: "hr", role: "HR", companyId: "company", fullName: "HR", mustChangePassword: false };
  await page.addInitScript(user => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })), user);
  let locationReads = 0;
  const sent: Record<string, unknown>[] = [];
  let offer: Record<string, unknown> | null = mode === "old" ? {
    id: "offer", status: "SENT", position: "Java", salary: 12000000, startDate: "2030-02-01",
    workLocation: "Địa chỉ offer cũ", responseDeadline: "2030-01-03T00:00:00Z", createdAt: "2026-12-01T00:00:00Z",
  } : null;
  await page.route("**/api/v1/**", route => {
    const request = route.request(), path = new URL(request.url()).pathname;
    const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,OPTIONS" };
    const json = (value: unknown) => route.fulfill({ headers, json: value });
    if (request.method() === "OPTIONS") return route.fulfill({ headers, status: 204 });
    if (path.endsWith("/auth/me")) return json(user);
    if (path.endsWith("/offer-location")) {
      locationReads++;
      if (mode === "old" || (mode === "retry" && locationReads === 1)) return route.fulfill({ headers, status: 503, json: { message: "Dịch vụ JD chưa sẵn sàng" } });
      if (mode === "missing") return json({ defaultBranchId: null, branches: [], blockedReason: "JD chưa có chi nhánh đang hoạt động trong các tỉnh đã chọn." });
      if (mode === "no-default") return json({ defaultBranchId: null, branches: [main], blockedReason: null });
      return json({ defaultBranchId: main.id, branches: mode === "stale" && sent.length ? [main] : [main, daNang], blockedReason: null });
    }
    if (path.endsWith("/applications/a/offer") && request.method() === "POST") {
      const body = request.postDataJSON();
      sent.push(body);
      if (mode === "stale" && sent.length === 1) {
        return route.fulfill({ headers, status: 409, json: { message: "Chi nhánh đã chọn không còn hợp lệ. Vui lòng chọn lại." } });
      }
      const branch = [main, daNang].find(item => item.id === body.branchId);
      if (!branch) return route.fulfill({ headers, status: 400, json: { message: "Thiếu chi nhánh" } });
      offer = { ...body, id: "offer", status: "SENT", workLocation: branch.name + " — " + branch.address + ", " + branch.city };
      return json(offer);
    }
    if (path.endsWith("/applications/a")) return json({
      id: "a", jobId: "job", jobTitle: "Java", companyId: "company", companyName: "Company", status: offer ? "OFFER" : "INTERVIEW",
      createdAt: "2026-12-01T00:00:00Z", updatedAt: "2026-12-01T00:00:00Z", candidate: { userId: "candidate", fullName: "Ứng viên", email: null },
      cvId: "cv", cvSnapshotUrl: "cv", coverLetter: null, match: null, rounds: [{ id: "round", applicationId: "a", roundNo: 1, name: "Final", interviewerEmail: "hr@example.test", result: "PASS", scheduledAt: null, schedule: { status: "DONE", startAt: "2026-12-01T00:00:00Z", endAt: "2026-12-01T01:00:00Z" } }],
      roundRevisions: [], history: [], allowedTransitions: [], offer,
    });
    return json({ items: [], total: 0 });
  });
  await page.goto("/hr/recruitment/a?tab=offer");

  return { locationReads: () => locationReads, sent };
}

async function fillOffer(page: Page) {
  await page.getByLabel("Lương gross/tháng (VND)").fill("12000000");
  await page.getByLabel("Ngày bắt đầu").fill("2030-02-01");
  await page.getByLabel("Hạn trả lời").fill("2030-01-03T07:00");
}

const branchPicker = (page: Page) => page.getByLabel("Chi nhánh làm việc", { exact: true });
const send = (page: Page) => page.getByRole("button", { name: "Gửi offer", exact: true });

test("offer defaults to attached branch and sends the branch HR chooses", async ({ page }) => {
  const state = await setup(page, "default");
  await expect(branchPicker(page)).toHaveValue(main.id);
  await branchPicker(page).selectOption(daNang.id);
  await fillOffer(page);
  await send(page).click();
  await expect(page.getByText(/Đà Nẵng — 456 Đường mới/)).toBeVisible();
  expect(state.sent[0]).toMatchObject({ branchId: daNang.id });
  expect(state.sent[0]).not.toHaveProperty("workLocation");
});

test("offer blocks when no eligible branches exist", async ({ page }) => {
  await setup(page, "missing");
  await expect(page.getByText(/JD chưa có chi nhánh đang hoạt động/)).toBeVisible();
  await expect(branchPicker(page)).toBeDisabled();
  await expect(send(page)).toBeDisabled();
});

test("offer requires a selection when JD has no default even with one choice", async ({ page }) => {
  await setup(page, "no-default");
  await expect(branchPicker(page)).toBeEnabled();
  await expect(branchPicker(page)).toHaveValue("");
  await expect(send(page)).toBeDisabled();
  await branchPicker(page).selectOption(main.id);
  await expect(send(page)).toBeEnabled();
});

test("location failure blocks send and allows retry", async ({ page }) => {
  await setup(page, "retry");
  await expect(send(page)).toBeDisabled();
  await page.getByRole("button", { name: "Thử lại địa điểm" }).click();
  await expect(branchPicker(page)).toHaveValue(main.id);
  await expect(send(page)).toBeEnabled();
});

test("stale branch refreshes options and requires selecting again", async ({ page }) => {
  const state = await setup(page, "stale");
  await branchPicker(page).selectOption(daNang.id);
  await fillOffer(page);
  await send(page).click();
  await expect(page.getByText(/Chi nhánh đã chọn không còn hợp lệ/)).toBeVisible();
  await expect(branchPicker(page).locator('option[value="da-nang"]')).toHaveCount(0);
  await expect(branchPicker(page)).toHaveValue("");
  await expect(send(page)).toBeDisabled();
  expect(state.sent).toHaveLength(1);
  await branchPicker(page).selectOption(main.id);
  await send(page).click();
  await expect(page.getByText(/Trụ sở — 123 Đường mới/)).toBeVisible();
  expect(state.sent[1]).toMatchObject({ branchId: main.id });
});

test("old offer displays saved location without a live branch dependency", async ({ page }) => {
  const state = await setup(page, "old");
  await expect(page.getByText("Địa chỉ offer cũ", { exact: false })).toBeVisible();
  expect(state.locationReads()).toBe(0);
});

for (const width of [1440, 768, 390]) {
  test("branch picker fits viewport " + width, async ({ page }) => {
    await page.setViewportSize({ width, height: 1000 });
    await setup(page, "default");
    await expect(branchPicker(page)).toHaveValue(main.id);
    await expect(branchPicker(page)).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    await page.screenshot({ path: "../.superpowers/sdd/2026-12-19-offer-branch-selection/offer-branch-" + width + ".png", fullPage: true });
  });
}
