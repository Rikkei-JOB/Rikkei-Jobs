import { expect, test, type Page } from "@playwright/test";

const formA = "10000000-0000-0000-0000-0000000000a1";
const javaId = "10000000-0000-0000-0000-0000000000c1";
const sqlId = "10000000-0000-0000-0000-0000000000c2";
const template = "10000000-0000-0000-0000-0000000000f1";
const round = "10000000-0000-0000-0000-0000000000e1";
const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,OPTIONS",
};

type Score = { criterionId: string; score: number | null; comment: string | null };

/** Máy chủ giả giữ trạng thái phiếu để tải lại trang vẫn đọc được bản nháp đã lưu. */
async function fixtures(page: Page, needsTemplate = false) {
  const state = {
    status: null as null | "DRAFT" | "SUBMITTED",
    scores: [] as Score[],
    overallComment: null as string | null,
    saves: 0,
    failSave: false,
    opened: null as Record<string, unknown> | null,
  };
  const form = () => ({
    id: formA, status: state.status ?? "DRAFT", scores: state.scores, overallComment: state.overallComment,
    criteria: [
      { criterionId: javaId, skillCode: "JAVA", description: "Viết mã Java rõ ràng, có xử lý lỗi.", weight: 0.6 },
      { criterionId: sqlId, skillCode: "SQL", description: "Thiết kế bảng và viết truy vấn đúng.", weight: 0.4 },
    ],
  });
  const intern = (userId: string, candidateName: string, batchId: string, title: string, status: string, evaluationId: string | null) => ({
    context: "INTERNSHIP", userId, candidateName, batchId, interviewRoundId: null, title, detail: "Cổng tuyển dụng nội bộ",
    dueAt: batchId === "IOC-12" ? "2099-12-30T16:59:59Z" : "2026-10-30T16:59:59Z", status, evaluationId, templateId: needsTemplate ? null : template,
  });

  await page.addInitScript((user) => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })),
    { id: "mentor-user", fullName: "Mentor Một", email: "mentor@example.test", role: "MENTOR", companyId: null, mustChangePassword: false });
  await page.route("**/api/v1/**", (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const method = request.method();
    const respond = (json: unknown, status = 200) => route.fulfill({ status, json, headers: cors });
    if (method === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    if (url.pathname.endsWith("/auth/me")) return respond({ id: "mentor-user", fullName: "Mentor Một", role: "MENTOR" });
    if (url.pathname.endsWith("/skills")) return respond([{ code: "JAVA", name: "Lập trình Java" }, { code: "SQL", name: "Cơ sở dữ liệu SQL" }]);
    if (url.pathname.endsWith("/evaluation-templates")) return respond([{ id: template, name: "Phiếu thực tập Backend", position: "Backend" }]);
    if (url.pathname.endsWith("/mentor/evaluation-tasks")) {
      if (method === "POST") {
        state.opened = request.postDataJSON();
        state.status ??= "DRAFT";
        return respond(form());
      }
      if (url.searchParams.get("context") === "INTERVIEW") {
        return respond({ remaining: 1, items: [{
          context: "INTERVIEW", userId: "u3", candidateName: "Lê Hải Yến", batchId: null, interviewRoundId: round,
          title: "Vòng 1 · Kỹ thuật", detail: "Java Developer · Rikkei", dueAt: "2026-12-21T16:59:59Z",
          status: "TODO", evaluationId: null, templateId: null,
        }] });
      }
      const items = [
        intern("u1", "Nguyễn Minh An", "IOC-09", "Đợt tháng 9", state.status ?? "TODO", state.status && formA),
        intern("u2", "Trần Bảo Ngọc", "IOC-12", "Đợt tháng 12", "TODO", null),
        intern("u1", "Nguyễn Minh An", "IOC-06", "Đợt tháng 6", "SUBMITTED", "10000000-0000-0000-0000-0000000000a2"),
      ];
      return respond({ items, remaining: items.filter((item) => item.status !== "SUBMITTED").length });
    }
    if (url.pathname.endsWith(`/evaluations/${formA}/candidate`)) {
      return respond({
        candidateName: "Nguyễn Minh An",
        skills: [{ code: "JAVA", name: "Java", score: 82, level: "GOOD" }, { code: "SQL", name: "SQL", score: 65, level: "FAIR" }],
        internship: {
          batchId: "IOC-09", batchName: "Đợt tháng 9", topicName: "Cổng tuyển dụng nội bộ", taskCount: 2,
          tasks: [{ title: "API quản lý tin tuyển dụng", acceptedScore: 8.5, acceptedAt: "2026-11-02" },
            { title: "Báo cáo ứng tuyển theo tuần", acceptedScore: 9, acceptedAt: "2026-11-20" }],
        },
      });
    }
    if (url.pathname.endsWith(`/evaluations/${formA}/submit`)) {
      state.status = "SUBMITTED";
      return respond(form());
    }
    if (url.pathname.endsWith(`/evaluations/${formA}`)) {
      if (method === "PUT") {
        if (state.failSave) return respond({ code: "INTERNAL_ERROR", message: "Lưu thất bại" }, 500);
        const body = request.postDataJSON();
        state.scores = body.scores;
        state.overallComment = body.overallComment;
        state.saves += 1;
      }
      return respond(form());
    }
    return respond({}, 404);
  });
  return state;
}

const score = (page: Page, name: string) => page.getByRole("spinbutton", { name: `Điểm ${name}` });
const comment = (page: Page, name: string) => page.getByRole("textbox", { name: `Nhận xét ${name}` });
const openComment = (page: Page, name: string) => page.getByRole("button", { name: `Thêm nhận xét ${name}` }).click();

test("danh sách: lọc theo đợt giữ khi tải lại, số phiếu còn lại", async ({ page }) => {
  await fixtures(page);
  await page.goto("/mentor/evaluations");
  const table = page.getByRole("region", { name: "Danh sách cần đánh giá" });
  // Mặc định chỉ hiện việc cần làm, quá hạn lên đầu; chưa lọc đợt thì không có thanh tiến độ.
  await expect(table.getByRole("row")).toHaveCount(3);
  await expect(page.getByText("Còn 2 phiếu chưa gửi, 1 quá hạn")).toBeVisible();
  await expect(table.getByRole("row").nth(1)).toContainText("Quá hạn");
  await expect(page.getByRole("progressbar")).toHaveCount(0);

  await page.getByRole("button", { name: "Đã gửi (1)" }).click();
  await expect(page).toHaveURL(/view=sent/);
  await expect(table.getByRole("row")).toHaveCount(2);
  await expect(table.getByText("Đợt tháng 6")).toBeVisible();
  await expect(table.getByText("Quá hạn")).toHaveCount(0);
  await page.getByRole("button", { name: "Cần làm (2)" }).click();
  await expect(table.getByRole("row")).toHaveCount(3);

  await page.getByRole("combobox", { name: "Lọc theo đợt" }).click();
  await page.getByRole("option", { name: "Đợt tháng 12" }).click();
  await expect(page).toHaveURL(/batch=IOC-12/);
  await page.reload();
  await expect(table.getByRole("row")).toHaveCount(2);
  await expect(page.getByText("Đợt này đã gửi 0/1 phiếu")).toBeVisible();
  await page.getByRole("button", { name: "Đã gửi (0)" }).click();
  await expect(page.getByText("Chưa có phiếu nào đã gửi.")).toBeVisible();

  await expect(page.getByRole("tab", { name: /Phỏng vấn/ })).toHaveCount(0);
});

test("phiếu đã gửi: mới nhất lên đầu, mỗi lần hiện 20 phiếu", async ({ page }) => {
  await fixtures(page);
  await page.route("**/mentor/evaluation-tasks?**", (route) => route.request().method() !== "GET" ? route.fallback() : route.fulfill({
    headers: cors,
    json: { remaining: 0, items: Array.from({ length: 25 }, (_, index) => ({
      context: "INTERNSHIP", userId: `u${index}`, candidateName: `Thực tập sinh ${index + 1}`, batchId: "IOC-01", interviewRoundId: null,
      title: "Đợt tháng 1", detail: null, dueAt: `2026-01-${String(index + 1).padStart(2, "0")}T10:00:00Z`,
      status: "SUBMITTED", evaluationId: `form-${index}`, templateId: template,
    })) },
  }));
  await page.goto("/mentor/evaluations");
  await expect(page.getByText("Bạn đã gửi hết phiếu.")).toBeVisible();
  await page.getByRole("button", { name: "Đã gửi (25)" }).click();
  const rows = page.getByRole("region", { name: "Danh sách cần đánh giá" }).getByRole("row");
  await expect(rows).toHaveCount(21);
  await expect(rows.nth(1)).toContainText("Thực tập sinh 25");
  await page.getByRole("button", { name: "Xem thêm phiếu (còn 5)" }).click();
  await expect(rows).toHaveCount(26);
});

test("đợt chưa có mẫu: mentor chọn mẫu rồi mới mở phiếu", async ({ page }) => {
  const state = await fixtures(page, true);
  await page.goto("/mentor/evaluations");
  await page.getByRole("button", { name: /Bắt đầu: Nguyễn Minh An/ }).click();
  const start = page.getByRole("button", { name: "Bắt đầu đánh giá" });
  await expect(start).toBeDisabled();
  await page.getByRole("combobox", { name: "Mẫu phiếu" }).click();
  await page.getByRole("option", { name: "Phiếu thực tập Backend" }).click();
  await start.click();
  await expect(page).toHaveURL(`/mentor/evaluations/${formA}`);
  expect(state.opened).toMatchObject({ context: "INTERNSHIP", userId: "u1", batchId: "IOC-09", templateId: template });
});

test("nhập dở rồi tải lại vẫn còn nháp, kể cả nhận xét chưa có điểm", async ({ page }) => {
  const state = await fixtures(page);
  await page.goto("/mentor/evaluations");
  await page.getByRole("button", { name: /Bắt đầu: Nguyễn Minh An/ }).click();
  await expect(page).toHaveURL(`/mentor/evaluations/${formA}`);
  await expect(page.getByText("API quản lý tin tuyển dụng")).toBeVisible();

  await score(page, "Lập trình Java").fill("85");
  await expect(page.getByLabel("Thanh trượt Lập trình Java")).toHaveValue("85");
  await expect(page.getByText("Xuất sắc")).toBeVisible();
  await expect(page.getByText("Đã chấm 1/2")).toBeVisible();
  await openComment(page, "Cơ sở dữ liệu SQL");
  await comment(page, "Cơ sở dữ liệu SQL").fill("Cần thêm chỉ mục");
  await comment(page, "Cơ sở dữ liệu SQL").blur();
  await expect(page.getByText(/Đã lưu lúc \d{2}:\d{2}/)).toBeVisible();
  expect(state.scores).toEqual([
    { criterionId: javaId, score: 85, comment: null },
    { criterionId: sqlId, score: null, comment: "Cần thêm chỉ mục" },
  ]);

  await page.reload();
  await expect(score(page, "Lập trình Java")).toHaveValue("85");
  await expect(score(page, "Cơ sở dữ liệu SQL")).toHaveValue("");
  await expect(comment(page, "Cơ sở dữ liệu SQL")).toHaveValue("Cần thêm chỉ mục");
});

test("tự lưu sau 30 giây khi vẫn đang đứng trong ô, không mất chữ đang gõ", async ({ page }) => {
  const state = await fixtures(page);
  await page.clock.install();
  await page.goto(`/mentor/evaluations/${formA}`);
  await page.getByLabel("Nhận xét chung").fill("Tiến bộ đều ");
  await expect(page.getByText("Có thay đổi chưa lưu")).toBeVisible();
  expect(state.saves).toBe(0);
  await page.clock.runFor(30_000);
  await expect(page.getByText(/Đã lưu lúc/)).toBeVisible();
  expect(state.saves).toBe(1);
  await expect(page.getByLabel("Nhận xét chung")).toBeFocused();
  // Bản lưu cắt khoảng trắng cuối, ô nhập thì giữ nguyên để người dùng gõ tiếp.
  await expect(page.getByLabel("Nhận xét chung")).toHaveValue("Tiến bộ đều ");
});

test("gửi cần đủ điểm và xác nhận, gửi xong chỉ xem", async ({ page }) => {
  const state = await fixtures(page);
  await page.goto(`/mentor/evaluations/${formA}`);
  await score(page, "Lập trình Java").fill("85");
  await page.getByRole("button", { name: "Gửi đánh giá" }).click();
  await expect(page.getByText("Nhập đủ điểm cho các tiêu chí")).toBeVisible();
  await expect(score(page, "Cơ sở dữ liệu SQL")).toBeFocused();
  await score(page, "Cơ sở dữ liệu SQL").fill("101");
  await expect(page.getByText("Điểm là số nguyên từ 0 đến 100.")).toBeVisible();
  await score(page, "Cơ sở dữ liệu SQL").fill("0");
  await page.getByRole("button", { name: "Gửi đánh giá" }).click();
  await expect(page.getByText(/Gửi xong không sửa được/)).toBeVisible();
  await page.getByRole("button", { name: "Huỷ" }).click();
  expect(state.status).not.toBe("SUBMITTED");

  await page.getByRole("button", { name: "Gửi đánh giá" }).click();
  await page.getByRole("button", { name: "Gửi phiếu", exact: true }).click();
  await expect(page.getByText("Đã gửi · Chỉ xem")).toBeVisible();
  await expect(page.getByText("0 / 100", { exact: true })).toBeVisible();
  await expect(page.locator("form input, form textarea")).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Gửi đánh giá" })).toHaveCount(0);

  await page.getByRole("link", { name: "Danh sách cần đánh giá" }).click();
  await expect(page.getByText("Còn 1 phiếu chưa gửi")).toBeVisible();
});

test("rời trang khi chưa lưu: liên kết, nút Back và tải lại đều cảnh báo", async ({ page }) => {
  const state = await fixtures(page);
  state.status = "DRAFT";
  state.failSave = true;
  const dialogs: string[] = [];
  let accept = false;
  page.on("dialog", (dialog) => {
    dialogs.push(dialog.type());
    return accept ? dialog.accept() : dialog.dismiss();
  });
  await page.goto("/mentor/evaluations");
  await page.getByRole("link", { name: /Tiếp tục: Nguyễn Minh An/ }).click();
  await score(page, "Lập trình Java").fill("70");
  await openComment(page, "Lập trình Java");
  await expect(page.getByRole("alert").filter({ hasText: "Lưu thất bại" })).toBeVisible();

  await page.getByRole("link", { name: "Danh sách cần đánh giá" }).click();
  await expect.poll(() => dialogs).toEqual(["confirm"]);
  await page.evaluate(() => window.history.back());
  await expect.poll(() => dialogs).toEqual(["confirm", "confirm"]);
  await expect(page).toHaveURL(`/mentor/evaluations/${formA}`);
  await expect(score(page, "Lập trình Java")).toHaveValue("70");
  await page.evaluate(() => setTimeout(() => window.location.reload(), 0));
  await expect.poll(() => dialogs).toEqual(["confirm", "confirm", "beforeunload"]);
  await expect(score(page, "Lập trình Java")).toHaveValue("70");

  accept = true;
  await page.getByRole("link", { name: "Danh sách cần đánh giá" }).click();
  await expect(page).toHaveURL("/mentor/evaluations");
});

test("từ 1440 xuống 360 px không tràn ngang, nút hành động luôn thấy được", async ({ page }) => {
  const state = await fixtures(page);
  state.status = "DRAFT";
  state.scores = [{ criterionId: javaId, score: 85, comment: "Mã rõ ràng, có xử lý lỗi." }];
  const overflow = () => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  for (const [width, height] of [[1440, 1000], [834, 1112], [390, 844], [360, 800]]) {
    await page.setViewportSize({ width, height });
    await page.goto("/mentor/evaluations");
    // Nút hành động phải nằm trong màn hình, không phải cuộn ngang mới thấy.
    await expect(page.getByRole("link", { name: /Tiếp tục: Nguyễn Minh An/ })).toBeInViewport({ ratio: 1 });
    expect(await overflow()).toBe(0);
    await page.goto(`/mentor/evaluations/${formA}`);
    await expect(score(page, "Lập trình Java")).toHaveValue("85");
    await expect(page.getByRole("button", { name: "Gửi đánh giá" })).toBeInViewport({ ratio: 1 });
    // Dưới 1200px phần tóm tắt thu gọn để phiếu nằm ngay đầu trang.
    if (width < 1200) await page.getByRole("button", { name: "Tóm tắt ứng viên" }).click();
    await expect(page.getByText("API quản lý tin tuyển dụng")).toBeVisible();
    expect(await overflow()).toBe(0);
  }
});

test("Mentor only sees internship tasks from old interview links", async ({ page }) => {
  await fixtures(page);
  const interviewRequests: string[] = [];
  page.on("request", request => {
    const url = new URL(request.url());
    if (url.pathname.endsWith("/mentor/rounds") || url.searchParams.get("context") === "INTERVIEW") {
      interviewRequests.push(url.pathname);
    }
  });
  await page.goto("/mentor");
  await expect(page.getByRole("link", { name: "Lịch phỏng vấn" })).toHaveCount(0);
  await page.goto("/mentor/schedule");
  await expect(page).toHaveURL("/mentor/evaluations");
  await page.goto("/mentor/reviews?round=previous-round");
  await expect(page).toHaveURL("/mentor/evaluations");
  await expect(page.getByRole("button", { name: /Bắt đầu: Nguyễn Minh An/ })).toBeVisible();
  expect(interviewRequests).toEqual([]);
});
