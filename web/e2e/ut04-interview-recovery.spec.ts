import { test, expect, type Page } from "@playwright/test";

async function fixture(page: Page, action: "round" | "result" | "slots", commit: boolean) {
  let writes = 0, lostResponse = false, detailUnavailable = true;
  const round = { id: "r", applicationId: "a", roundNo: 1, name: "Kỹ thuật", interviewerEmail: "mentor@example.test", result: "PENDING", score: null, note: null, slots: [] as unknown[], slotMutationId: null as string | null, schedule: action === "result" ? { id: "schedule", roundId: "r", slotId: "slot", startAt: "2026-11-20T00:00:00Z", endAt: "2026-11-20T01:00:00Z", status: "DONE", meetUrl: null } : null, createdAt: "2026-11-20T00:00:00Z", scheduledAt: null };
  const rounds = action === "round" ? [] : [round];
  const interviewers = [
    { id: "other-hr", fullName: "Nguyễn An", email: "new@example.test" },
    { id: "hr", fullName: "Nguyễn An", email: "hr@example.test" },
  ];
  let rosterStatus = 200;
  let roster: typeof interviewers = interviewers;
  let requestBody: unknown;
  await page.addInitScript(() => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test", user: { id: "hr", role: "HR", fullName: "HR", companyId: "company", mustChangePassword: false } }, version: 0 })));
  await page.route("**/api/v1/**", async route => {
    const req = route.request(), path = new URL(req.url()).pathname;
    const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,PUT,OPTIONS" };
    const reply = (json: unknown) => route.fulfill({ json, headers });
    if (req.method() === "OPTIONS") return route.fulfill({ status: 204, headers });
    if (path.endsWith("/auth/me")) return reply({ id: "hr", role: "HR", companyId: "company" });
    if (path.endsWith("/companies/me/interviewers")) {
      return route.fulfill({ status: rosterStatus, headers, json: roster });
    }
    if (["POST", "PUT"].includes(req.method())) {
      requestBody = req.postDataJSON();
      writes++; lostResponse = true;
      if (commit) {
        const payload = req.postDataJSON();
        if (action === "round") rounds.push({ ...round, id: payload.roundId ?? "new-round", name: payload.name, interviewerEmail: "updated@example.test" });
        else if (action === "result") Object.assign(round, payload);
        else { round.slots = payload.slots.map((slot: { startAt: string; endAt: string }, index: number) => ({ ...slot, id: `s${index}`, status: "OPEN", startAt: new Date(slot.startAt).toISOString(), endAt: new Date(slot.endAt).toISOString() })); round.slotMutationId = payload.mutationId; }
      }
      return route.abort("failed");
    }
    if (path.endsWith("/applications/a")) {
      if (lostResponse && detailUnavailable) return route.abort("failed");
      return reply({ id: "a", jobId: "job", jobTitle: "Java Developer", companyName: "Rikkei", status: "INTERVIEW", candidate: { fullName: "Nguyễn An", userId: "candidate" }, createdAt: "2026-11-20T00:00:00Z", rounds, roundRevisions: [], history: [], allowedTransitions: [], offer: null });
    }
    if (path.endsWith("/board")) return reply({ jobId: "job", jobTitle: "Java Developer", companyId: "company", companyName: "Rikkei", readOnly: false, withdrawnCount: 0, matchDataAvailable: true, columns: ["SUBMITTED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"].map(status => ({ status, count: status === "INTERVIEW" ? 1 : 0, hasMore: false, items: status === "INTERVIEW" ? [{ applicationId: "a", candidateName: "Nguyễn An", matchScore: 80, matchStale: false, appliedAt: "2026-11-20T00:00:00Z" }] : [] })) });
    return reply({ items: [], total: 0 });
  });
  return {
    writes: () => writes,
    requestBody: () => requestBody,
    allowDetail: () => { detailUnavailable = false; },
    setRoster: (status: number, items: typeof interviewers = interviewers) => { rosterStatus = status; roster = items; },
  };
}

for (const action of ["round", "result", "slots"] as const) for (const commit of [true, false]) {
  test(`${action}: lost response ${commit ? "after commit" : "without commit"} blocks replay until authoritative reconciliation`, async ({ page }) => {
    const state = await fixture(page, action, commit);
    await page.goto("/hr/jobs/job/board?applicationId=a");
    await page.getByRole("tab", { name: "Phỏng vấn", exact: true }).click();
    let submit;
    if (action === "round") {
      await page.getByLabel("Tên vòng", { exact: true }).fill("Vòng mới");
      const picker = page.getByLabel("Người phỏng vấn", { exact: true });
      await expect(picker.locator("option").nth(1)).toHaveText(/Tôi/);
      await expect(page.getByRole("searchbox", { name: "Tìm HR" })).toHaveCount(0);
      await expect(picker.locator('option[value="other-hr"]')).toHaveText(/new@example.test/);
      await picker.selectOption("other-hr");
      if (commit) {
        const rounds = page.getByRole("heading", { name: "Vòng phỏng vấn", exact: true }).locator("..");
        for (const width of [1280, 390]) {
          await page.setViewportSize({ width, height: 900 });
          await rounds.screenshot({ path: "../.superpowers/verification/hr-interviewer-" + width + ".png" });
        }
        await page.setViewportSize({ width: 1280, height: 720 });
      }
      submit = page.getByRole("button", { name: "Thêm vòng", exact: true });
    } else if (action === "result") {
      await page.getByRole("button", { name: "Cập nhật kết quả", exact: true }).click();
      await page.getByLabel("Kết quả vòng 1", { exact: true }).click();
      await page.getByRole("option", { name: "Đạt", exact: true }).click();
      await expect(page.getByLabel("Điểm vòng 1", { exact: true })).toHaveCount(0);
      // UI-02: ô ghi chú là RichTextEditor (contenteditable) nên dùng vai trò textbox thay cho getByLabel/textarea.
      await page.getByRole("textbox", { name: "Ghi chú vòng 1" }).fill("Bản nháp kết quả");
      submit = page.getByRole("button", { name: "Lưu kết quả", exact: true });
    } else {
      await page.getByRole("button", { name: "Đề xuất lịch", exact: true }).click();
      await page.getByLabel("Ngày phỏng vấn khung 1").fill("2027-01-10");
      await page.getByLabel("Giờ bắt đầu khung 1").fill("09:00");
      submit = page.getByRole("button", { name: "Lưu thay đổi", exact: true });
    }
    await submit.click();
    const reconcile = page.getByRole("button", { name: "Kiểm tra lại kết quả", exact: true });
    await expect(reconcile).toBeVisible();
    if (action === "round") {
      expect(state.requestBody()).toMatchObject({ name: "Vòng mới", interviewerId: "other-hr", roundId: expect.any(String) });
    }
    await expect(submit).toBeDisabled();
    await expect(page.getByRole("button", { name: "Đóng hồ sơ", exact: true, includeHidden: true })).toBeDisabled();
    await reconcile.click();
    await expect(reconcile).toBeEnabled();
    await expect(submit).toBeDisabled();
    expect(state.writes()).toBe(1);
    state.allowDetail();
    await reconcile.click();
    await expect(reconcile).toHaveCount(0);
    await expect(page.getByRole("button", { name: "Đóng hồ sơ", exact: true, includeHidden: true })).toBeEnabled();
    if (!commit) {
      await expect(submit).toBeEnabled();
      // UI-02: ghi chú là RichTextEditor (contenteditable, không có value) nên dùng textbox + toContainText.
      if (action === "result") await expect(page.getByRole("textbox", { name: "Ghi chú vòng 1" })).toContainText("Bản nháp kết quả");
      else await expect(page.getByLabel(action === "round" ? "Tên vòng" : "Giờ bắt đầu khung 1", { exact: true })).toHaveValue(action === "round" ? "Vòng mới" : "09:00");
    } else if (action === "round") await expect(page.getByRole("heading", { name: /Vòng 1 · Vòng mới/ })).toBeVisible();
    else await expect(page.getByRole("button", { name: "Đóng", exact: true })).toHaveCount(0);
    expect(state.writes()).toBe(1);
  });
}

test("interviewer choices recover from a roster failure and require a selection", async ({ page }) => {
  const state = await fixture(page, "round", true);
  state.setRoster(503, []);
  await page.goto("/hr/jobs/job/board?applicationId=a");
  await page.getByRole("tab", { name: "Phỏng vấn", exact: true }).click();
  await page.getByLabel("Tên vòng", { exact: true }).fill("Vòng mới");
  const submit = page.getByRole("button", { name: "Thêm vòng", exact: true });
  await expect(submit).toBeDisabled();
  const retry = page.getByRole("button", { name: "Thử lại danh sách HR" });
  await expect(retry).toBeVisible();
  state.setRoster(200, []);
  await retry.click();
  await expect(page.getByText("Không có HR đang hoạt động để chọn.")).toBeVisible();
  await expect(submit).toBeDisabled();
  state.setRoster(200);
  await retry.click();
  await page.getByLabel("Người phỏng vấn", { exact: true }).selectOption("hr");
  await expect(submit).toBeEnabled();
  await submit.click();
  await expect.poll(state.writes).toBe(1);
  expect(state.requestBody()).toMatchObject({ name: "Vòng mới", interviewerId: "hr" });
});
