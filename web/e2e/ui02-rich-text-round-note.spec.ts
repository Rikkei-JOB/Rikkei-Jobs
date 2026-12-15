import { test, expect, type Locator, type Page } from "@playwright/test";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,OPTIONS",
};

const ts = "2026-11-17T00:00:00Z";
const applicationId = "application";
const roundId = "round";
// Lịch đã kết thúc từ lâu so với giờ thật nên vòng luôn ở trạng thái chờ đánh giá.
const endedSchedule = { id: "schedule", roundId, slotId: "slot", startAt: "2026-11-16T23:00:00Z", endAt: ts, status: "DONE", meetUrl: null };

type Role = "HR" | "MENTOR";
type MockRound = Record<string, unknown> & { result: string; note: string | null };

function makeRound(overrides: Partial<MockRound> = {}): MockRound {
  return {
    id: roundId, applicationId, roundNo: 1, name: "Kỹ thuật", interviewerEmail: "reviewer@example.test",
    scheduledAt: "2026-11-16T23:00:00Z", schedule: endedSchedule, slots: [], result: "PENDING", note: null, createdAt: ts,
    ...overrides,
  };
}

/** Đợi CKEditor dựng xong vùng soạn theo tên truy cập (lần đầu dev server biên dịch CKEditor khá lâu). */
async function waitForEditor(page: Page, name: string | RegExp): Promise<Locator> {
  const editor = page.getByRole("textbox", { name });
  await expect(editor).toBeVisible({ timeout: 60_000 });
  await expect(editor).toHaveAttribute("contenteditable", "true");
  return editor;
}

/** Giả lập phiên đăng nhập và API; trả về các body PUT đã bắt được. */
async function fixture(page: Page, role: Role, round: MockRound, revisions: Record<string, unknown>[] = []) {
  const user = { id: "reviewer", role, fullName: "Người đánh giá", email: "reviewer@example.test", companyId: role === "HR" ? "company" : null, mustChangePassword: false };
  await page.addInitScript(u => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user: u }, version: 0 })), user);
  const puts: Record<string, unknown>[] = [];
  await page.route("**/api/v1/**", route => {
    const request = route.request();
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const path = new URL(request.url()).pathname;
    let json: unknown = {};
    if (path.endsWith("/auth/me")) json = user;
    if (path.endsWith(`/applications/${applicationId}`)) {
      json = { id: applicationId, jobId: "job", jobTitle: "Java Developer", companyId: "company", companyName: "Rikkei", candidate: { userId: "candidate", fullName: "Ứng viên" }, status: "INTERVIEW", rounds: [round], roundRevisions: revisions, history: [], allowedTransitions: [], matchStatus: "UNAVAILABLE", createdAt: ts };
    }
    if (path.endsWith("/mentor/rounds") && request.method() === "GET") {
      json = { items: [{ jobTitle: "Java Developer", companyName: "Rikkei", applicationStatus: "INTERVIEW", round }], total: 1, page: 1, size: 100 };
    }
    if (request.method() === "PUT") {
      const body = request.postDataJSON() as Record<string, unknown>;
      puts.push(body);
      Object.assign(round, { result: body.result, note: body.note });
      json = round;
    }
    return route.fulfill({ headers: cors, json });
  });
  return puts;
}

const card = (page: Page) => page.getByRole("article", { name: "Vòng 1 · Kỹ thuật" });
// Thẻ vòng của HR không có aria-label nên tìm theo tiêu đề bên trong.
const hrCard = (page: Page) => page.locator("article").filter({ has: page.getByRole("heading", { name: "Vòng 1 · Kỹ thuật" }) });

test.describe("UI-02 ghi chú vòng phỏng vấn có định dạng", () => {
  test.describe.configure({ timeout: 120_000 });

  test("mentor soạn chữ đậm và danh sách rồi lưu: payload note có <strong> và <li>", async ({ page }) => {
    const puts = await fixture(page, "MENTOR", makeRound());
    await page.goto("/mentor/reviews?tab=all");

    const editor = await waitForEditor(page, /Nhận xét chuyên môn/);
    await card(page).getByText("Đạt", { exact: true }).click();

    await editor.click();
    await page.keyboard.type("Nền tảng ");
    await page.keyboard.press("Control+B");
    await page.keyboard.type("rất tốt");
    await page.keyboard.press("Control+B");
    await page.keyboard.press("Enter");
    await card(page).getByRole("button", { name: /Bulleted List|Danh sách/ }).first().click();
    await page.keyboard.type("Thiết kế REST API");

    await card(page).getByRole("button", { name: "Lưu đánh giá" }).click();

    await expect.poll(() => puts.length).toBe(1);
    expect(puts[0].result).toBe("PASS");
    expect(String(puts[0].note)).toContain("<strong>");
    expect(String(puts[0].note)).toMatch(/<li[ >]/);
  });

  test("mentor mở ghi chú cũ dạng văn bản thuần: form không dirty và không có ô lý do", async ({ page }) => {
    const puts = await fixture(page, "MENTOR", makeRound({ note: "Ứng viên nắm vững Java\nCần cải thiện SQL" }));
    await page.goto("/mentor/reviews?tab=all");

    const editor = await waitForEditor(page, /Nhận xét chuyên môn/);
    await expect(editor).toContainText("Ứng viên nắm vững Java");
    await expect(editor).toContainText("Cần cải thiện SQL");

    await expect(page.getByText("Có thay đổi chưa lưu")).toHaveCount(0);
    await expect(page.getByLabel(/Lý do chỉnh sửa/)).toHaveCount(0);
    await expect(card(page).getByRole("button", { name: "Lưu đánh giá" })).toBeDisabled();
    expect(puts).toHaveLength(0);
  });

  test("mentor chọn Không tham dự khi ghi chú rỗng bị chặn và không gửi", async ({ page }) => {
    const puts = await fixture(page, "MENTOR", makeRound());
    await page.goto("/mentor/reviews?tab=all");

    await waitForEditor(page, /Nhận xét chuyên môn/);
    await card(page).getByText("Không tham dự", { exact: true }).click();
    await card(page).getByRole("button", { name: "Lưu đánh giá" }).click();

    await expect(page.getByRole("alert").filter({ hasText: "Nhập nhận xét khi ghi nhận Không tham dự." })).toBeVisible();
    expect(puts).toHaveLength(0);
  });

  test("thẻ tóm tắt hiển thị định dạng và không chạy script trong dữ liệu", async ({ page }) => {
    const note = "<p>Tổng quan <strong>tốt</strong></p><ul><li>Java</li><li>SQL</li></ul><script>window.__xss=1</script>";
    await fixture(page, "MENTOR", makeRound({ result: "PASS", note }));
    await page.goto("/mentor/reviews?tab=done");

    const summary = card(page).locator(".mtr-summary");
    await expect(summary).toBeVisible();
    await expect(summary.locator("strong")).toHaveText("tốt");
    await expect(summary.locator("li")).toHaveCount(2);
    await expect(summary.locator("script")).toHaveCount(0);
    expect(await page.evaluate(() => (window as unknown as { __xss?: number }).__xss)).toBeUndefined();
  });

  test("HR xem ghi chú đã định dạng và lịch sử sửa không chứa thẻ thô", async ({ page }) => {
    const note = "<p>Mới <strong>xuất sắc</strong></p><ul><li>Java</li></ul><script>window.__xss=1</script>";
    const revision = {
      id: "revision", roundId, oldResult: "PENDING", newResult: "PASS",
      oldNote: "<p>Bản cũ <em>tạm</em></p>", newNote: "<p>Mới <strong>xuất sắc</strong></p>",
      reason: "Bổ sung nhận xét", actorId: "actor-1", createdAt: ts,
    };
    await fixture(page, "HR", makeRound({ result: "PASS", note }), [revision]);
    await page.goto(`/hr/recruitment/${applicationId}?tab=interviews`);

    const article = hrCard(page);
    await expect(article).toBeVisible({ timeout: 60_000 });
    await article.getByText("Xem chi tiết").click();

    const noteBlock = article.locator("div", { has: page.locator("strong", { hasText: "Ghi chú:" }) }).last();
    await expect(noteBlock.locator("strong", { hasText: "xuất sắc" })).toBeVisible();
    await expect(noteBlock.locator("li")).toHaveText("Java");
    await expect(article.locator("script")).toHaveCount(0);
    expect(await page.evaluate(() => (window as unknown as { __xss?: number }).__xss)).toBeUndefined();

    const history = article.locator("p", { hasText: "Người sửa: actor-1" });
    await expect(history).toContainText("Ghi chú: Bản cũ tạm → Mới xuất sắc");
    await expect(history).not.toContainText("<p>");
    await expect(history).not.toContainText("<strong>");
    await expect(history).not.toContainText("<em>");
  });

  test("HR sửa ghi chú khi vòng đã có kết quả bị đòi lý do chỉnh sửa", async ({ page }) => {
    const puts = await fixture(page, "HR", makeRound({ result: "PASS", note: "<p>Ghi chú ban đầu</p>" }));
    await page.goto(`/hr/recruitment/${applicationId}?tab=interviews`);

    await hrCard(page).getByRole("button", { name: "Sửa kết quả", exact: true }).click({ timeout: 60_000 });
    const editor = await waitForEditor(page, "Ghi chú vòng 1");
    await expect(page.getByLabel("Lý do chỉnh sửa vòng 1")).toBeVisible();

    await editor.click();
    await page.keyboard.press("Control+End");
    await page.keyboard.type(" bổ sung");
    await page.getByRole("button", { name: "Lưu kết quả", exact: true }).click();

    // Ô lý do là bắt buộc (required) nên trình duyệt chặn gửi ngay khi để trống.
    const reason = page.getByLabel("Lý do chỉnh sửa vòng 1");
    await expect(reason).toHaveAttribute("required", "");
    expect(await reason.evaluate(el => (el as HTMLTextAreaElement).validity.valueMissing)).toBe(true);
    expect(puts).toHaveLength(0);

    // Có nhập lý do thì mới gửi được.
    await reason.fill("Bổ sung nhận xét");
    await page.getByRole("button", { name: "Lưu kết quả", exact: true }).click();
    await expect.poll(() => puts.length).toBe(1);
    expect(puts[0].reason).toBe("Bổ sung nhận xét");
  });
});
