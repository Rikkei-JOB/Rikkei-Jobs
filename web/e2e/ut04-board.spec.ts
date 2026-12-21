import { resolve } from "node:path";
import { mkdirSync } from "node:fs";
import { test, expect, type Page } from "@playwright/test";

const statuses = [
  "SUBMITTED",
  "SCREENING",
  "INTERVIEW",
  "OFFER",
  "HIRED",
  "REJECTED",
];
const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
};
async function fixture(page: Page, role = "HR", scenario = "normal") {
  let current = scenario === "offer" ? "INTERVIEW" : "SUBMITTED";
  let offer: unknown = null;
  let blockDetail = false;
  await page.addInitScript(
    (role) =>
      localStorage.setItem(
        "rikkei-jobs-auth",
        JSON.stringify({
          state: {
            token: "board-token",
            user: {
              id: "hr",
              role,
              fullName: "HR A",
              companyId: "company",
              mustChangePassword: false,
            },
          },
          version: 0,
        }),
      ),
    role,
  );
  await page.route("**/api/v1/**", async (route) => {
    const request = route.request(),
      url = new URL(request.url()),
      path = url.pathname;
    const reply = (json: unknown, status = 200) =>
      route.fulfill({ json, status, headers: cors });
    if (request.method() === "OPTIONS")
      return route.fulfill({ status: 204, headers: cors });
    if (path.endsWith("/offer-location")) return reply({ defaultBranchId: "main", branches: [{ id: "main", name: "Trụ sở", address: "123 Đường mới", city: "Hà Nội" }], blockedReason: null });
    if (path.endsWith("/auth/me"))
      return reply({ id: "hr", role, companyId: "company" });
    if (path.endsWith("/transition")) {
      const next = request.postDataJSON().toStatus;
      if (next === "OFFER")
        return reply({ message: "Không thể chuyển trực tiếp sang Offer" }, 409);
      current = next;
      if (scenario === "unconfirmed") {
        blockDetail = true;
        return route.abort("failed");
      }
      if (scenario === "network") return route.abort("failed");
      return reply({ status: current });
    }
    if (path.endsWith("/applications/a/offer")) {
      offer = { ...request.postDataJSON(), workLocation: "Trụ sở — 123 Đường mới, Hà Nội", status: "SENT" };
      current = "OFFER";
      return reply(offer);
    }
    if (path.endsWith("/board/matches/refresh"))
      return reply({
        processed: 1,
        total: 1,
        failedCount: 0,
        nextCursor: null,
        done: true,
      });
    if (path.endsWith("/applications/a") && blockDetail) {
      blockDetail = false;
      return route.abort("failed");
    }
    if (path.endsWith("/applications/a"))
      return reply({
        id: "a",
        jobId: "job",
        jobTitle: "Java Developer",
        companyName: "Rikkei",
        status: current,
        candidate: { fullName: "Nguyễn An", userId: "candidate" },
        createdAt: "2026-11-20T00:00:00Z",
        rounds:
          scenario === "offer"
            ? [
                {
                  id: "round",
                  roundNo: 1,
                  name: "Kỹ thuật",
                  interviewerEmail: "mentor@example.test",
                  result: "PASS",
                  schedule: { id: "ended", roundId: "round", slotId: "slot", startAt: "2026-11-20T00:00:00Z", endAt: "2026-11-20T01:00:00Z", status: "DONE", meetUrl: null },
                  score: 90,
                  slots: [],
                },
              ]
            : [],
        roundRevisions: [],
        history: [],
        offer,
        allowedTransitions: ["SCREENING", "REJECTED"],
      });
    if (path.endsWith("/board")) {
      const requested = url.searchParams.get("status"),
        more = url.searchParams.has("cursor");
      return reply({
        jobId: "job",
        jobTitle: "Java Developer",
        companyId: "company",
        companyName: "Rikkei",
        readOnly: role === "STAFF",
        withdrawnCount: 1,
        matchDataAvailable: scenario !== "outage",
        columns: (requested ? [requested] : statuses).map((status) => ({
          status,
          count: status === current ? 31 : status === "WITHDRAWN" ? 1 : 0,
          hasMore: status === current && !more,
          nextCursor: "next",
          items:
            status === current || status === "WITHDRAWN"
              ? [
                  {
                    applicationId: more
                      ? "b"
                      : status === "WITHDRAWN"
                        ? "w"
                        : "a",
                    candidateName: more
                      ? "Trần Bình"
                      : status === "WITHDRAWN"
                        ? "Đã rút hồ sơ"
                        : "Nguyễn An",
                    matchScore: 0,
                    matchComputedAt: "2026-12-01T00:00:00Z",
                    matchStale: true,
                    appliedAt: "2026-11-20T00:00:00Z",
                    nextInterviewAt: null,
                  },
                ]
              : [],
        })),
      });
    }
    return reply({ items: [], total: 0 });
  });
}
test("six columns, zero score, load more, withdrawn and backend filters", async ({
  page,
}) => {
  await fixture(page);
  await page.goto("/hr/jobs/job/board");
  await expect(
    page.getByRole("heading", { name: "Java Developer" }),
  ).toBeVisible();
  await expect(page.locator("[data-board-column]")).toHaveCount(6);
  await expect(page.getByText("0/100", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Xem thêm Đã gửi" }).click();
  await expect(
    page.getByRole("button", { name: "Trần Bình", exact: true }),
  ).toBeVisible();
  await page.getByRole("button", { name: "Đã rút (1)" }).click();
  await expect(
    page.getByRole("button", { name: "Đã rút hồ sơ", exact: true }),
  ).toBeVisible();
  await page.getByLabel("Tìm tên ứng viên").fill("An");
  const request = page.waitForRequest(
    (r) =>
      r.url().includes("/board?") &&
      new URL(r.url()).searchParams.get("q") === "An",
  );
  await page.getByRole("button", { name: "Áp dụng bộ lọc" }).click();
  await request;
});
test("invalid transition rolls back, valid transition survives reload", async ({
  page,
}) => {
  await fixture(page);
  await page.goto("/hr/jobs/job/board");
  await page.getByLabel("Chuyển bước Nguyễn An").click();
  await page.getByRole("option", { name: "Offer", exact: true }).click();
  await expect(page.locator(".utb-error[role=alert]")).toContainText(
    "Không thể chuyển",
  );
  await expect(
    page
      .locator('[data-board-column="SUBMITTED"]')
      .getByText("Nguyễn An", { exact: true }),
  ).toBeVisible();
  await page.getByLabel("Chuyển bước Nguyễn An").click();
  await page.getByRole("option", { name: "Sàng lọc", exact: true }).click();
  await page.reload();
  await expect(
    page
      .locator('[data-board-column="SCREENING"]')
      .getByText("Nguyễn An", { exact: true }),
  ).toBeVisible();
});
test("STAFF job dropdown stays inside its toolbar with long titles", async ({ page }) => {
  await fixture(page, "STAFF");
  const title = "Chuyên viên phát triển phần mềm Java cấp cao làm việc tại doanh nghiệp công nghệ thông tin Rikkei";
  await page.route("**/api/v1/staff/jobs?**", (route) => route.fulfill({
    json: { items: [{ id: "job", title }], total: 1 }, headers: cors,
  }));
  await page.route("**/api/v1/staff/companies?**", (route) => route.fulfill({
    json: { items: [{ id: "company", name: "Rikkei" }], total: 1 }, headers: cors,
  }));
  mkdirSync(resolve(__dirname, "../../.playwright-mcp/ut04"), { recursive: true });
  for (const width of [1440, 834, 390, 360]) {
    await page.setViewportSize({ width, height: 1000 });
    await page.goto("/staff/recruitment-board?companyId=company&jobId=job");
    const trigger = page.getByRole("combobox", { name: "Tin tuyển dụng", exact: true });
    await expect(trigger).toContainText(title);
    const bounds = await trigger.evaluate((element) => {
      const field = element.closest("label")!.getBoundingClientRect();
      const toolbar = element.closest(".utb-toolbar")!.getBoundingClientRect();
      const button = element.getBoundingClientRect();
      return { fieldRight: field.right, toolbarRight: toolbar.right, buttonRight: button.right, buttonWidth: button.width, fieldWidth: field.width };
    });
    expect(bounds.buttonRight).toBeLessThanOrEqual(bounds.toolbarRight);
    expect(bounds.buttonWidth).toBeLessThanOrEqual(bounds.fieldWidth);
    await trigger.click();
    const option = page.getByRole("option", { name: title, exact: true });
    await expect(option).toBeVisible();
    const popup = page.locator(".ui-select-popup");
    expect(await popup.evaluate((element) => {
      const rect = element.getBoundingClientRect();
      return rect.left >= 0 && rect.right <= innerWidth && element.scrollWidth <= element.clientWidth;
    })).toBe(true);
    await page.screenshot({ path: resolve(__dirname, `../../.playwright-mcp/ut04/job-dropdown-${width}.png`), fullPage: true });
    await page.keyboard.press("Escape");
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  }
});

test("STAFF board is read only", async ({ page }) => {
  await fixture(page, "STAFF");
  await page.goto("/staff/recruitment-board?companyId=company&jobId=job");
  await expect(page.getByText("Chỉ đọc", { exact: true })).toBeVisible();
  await expect(page.getByLabel("Chuyển bước Nguyễn An")).toHaveCount(0);
  await expect(page.getByRole("button", { name: /Kéo Nguyễn An/ })).toHaveCount(
    0,
  );
});

test("offer drawer stays on board, cancellation keeps column and send uses UT07", async ({
  page,
}) => {
  await fixture(page, "HR", "offer");
  await page.goto("/hr/jobs/job/board");
  await page.getByLabel("Chuyển bước Nguyễn An").click();
  await page.getByRole("option", { name: "Offer", exact: true }).click();
  await expect(page.getByRole("dialog")).toBeVisible();
  await expect(page).toHaveURL(/applicationId=a/);
  await expect(
    page
      .locator('[data-board-column="INTERVIEW"]')
      .getByText("Nguyễn An", { exact: true }),
  ).toBeVisible();
  await page.getByRole("button", { name: "Đóng hồ sơ" }).click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await page.getByLabel("Chuyển bước Nguyễn An").click();
  await page.getByRole("option", { name: "Offer", exact: true }).click();
  await page.getByLabel("Lương gross/tháng (VND)").fill("15000000");
  await page.getByLabel("Ngày bắt đầu").fill("2027-01-10");
  await expect(page.getByLabel("Chi nhánh làm việc")).toHaveValue("main");
  await page.getByLabel("Hạn trả lời").fill("2027-01-05T12:00");
  await page.getByRole("button", { name: "Gửi offer", exact: true }).click();
  await expect(page.getByText("15.000.000", { exact: false })).toBeVisible();
  await page.getByRole("button", { name: "Đóng hồ sơ" }).click();
  await expect(
    page
      .locator('[data-board-column="OFFER"]')
      .getByText("Nguyễn An", { exact: true }),
  ).toBeVisible();
  await page.getByLabel("Chuyển bước Nguyễn An").click();
  await page.getByRole("option", { name: "Đã nhận offer", exact: true }).click();
  await expect(page.locator(".utb-error[role=alert]")).toContainText(
    "Ứng viên chấp nhận",
  );
});
test("timeout after commit reconciles without replaying transition", async ({
  page,
}) => {
  await fixture(page, "HR", "network");
  let writes = 0;
  page.on("request", (r) => {
    if (r.url().endsWith("/transition")) writes++;
  });
  await page.goto("/hr/jobs/job/board");
  await page.getByLabel("Chuyển bước Nguyễn An").click();
  await page.getByRole("option", { name: "Sàng lọc", exact: true }).click();
  await expect(page.locator(".utb-error[role=alert]")).toContainText(
    "Đã kiểm tra lại",
  );
  await expect(
    page
      .locator('[data-board-column="SCREENING"]')
      .getByText("Nguyễn An", { exact: true }),
  ).toBeVisible();
  expect(writes).toBe(1);
});
test("responsive evidence and drawer focus", async ({ page }) => {
  await fixture(page);
  mkdirSync(resolve(__dirname, "../../.playwright-mcp/ut04"), {
    recursive: true,
  });
  for (const [name, width, height] of [
    ["desktop", 1440, 1000],
    ["tablet", 834, 1112],
    ["mobile", 390, 844],
    ["narrow", 360, 844],
  ] as const) {
    await page.setViewportSize({ width, height });
    await page.goto("/hr/jobs/job/board");
    await expect(page.getByText("0/100", { exact: true })).toBeVisible();
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    ).toBe(true);
    const board = page.getByRole("region", { name: "Bảng tuyển dụng", exact: true });
    await expect(board.locator("[data-board-column]")).toHaveCount(6);
    expect(await board.evaluate((element) => element.scrollWidth <= element.clientWidth)).toBe(true);
    const columns = await board.locator("[data-board-column]").evaluateAll((elements) =>
      elements.map((element) => {
        const { left, right, top } = element.getBoundingClientRect();
        return { left, right, top };
      }),
    );
    for (const column of columns) {
      expect(column.left).toBeGreaterThanOrEqual(0);
      expect(column.right).toBeLessThanOrEqual(width);
    }
    if (width === 1440) expect(new Set(columns.map((column) => column.top)).size).toBe(1);
    if (width <= 390) expect(new Set(columns.map((column) => column.top)).size).toBe(6);
    await page.evaluate(() => {
      const label = document.createElement("p");
      label.textContent = "DỮ LIỆU KIỂM THỬ UT-04";
      label.style.cssText =
        "padding:8px;background:#fffbeb;color:#92400e;font-size:12px";
      document.querySelector(".utb-page")?.prepend(label);
    });
    await page.screenshot({
      path: resolve(__dirname, `../../.playwright-mcp/ut04/board-${name}.png`),
      fullPage: true,
    });
  }
  await page.getByRole("button", { name: "Nguyễn An", exact: true }).click();
  await expect(page.getByRole("dialog")).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(page.getByRole("dialog")).toHaveCount(0);
});

test("keyboard drag can move a submitted card to screening", async ({
  page,
}) => {
  await fixture(page);
  await page.goto("/hr/jobs/job/board");
  const handle = page.getByRole("button", { name: "Kéo Nguyễn An" });
  await handle.focus();
  await page.keyboard.press("Space");
  for (let step = 0; step < 12; step++) await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Space");
  await expect(
    page
      .locator('[data-board-column="SCREENING"]')
      .getByText("Nguyễn An", { exact: true }),
  ).toBeVisible();
});
test("drawer rejects a tampered application from a different JD", async ({
  page,
}) => {
  await fixture(page);
  await page.goto("/hr/jobs/other/board?applicationId=a");
  await expect(page.getByRole("dialog").getByRole("alert")).toContainText(
    "không thuộc tin tuyển dụng",
  );
  await expect(page.getByRole("button", { name: "Tải CV đã nộp" })).toHaveCount(
    0,
  );
});

test("unconfirmed transition remains locked until explicit reconciliation succeeds", async ({
  page,
}) => {
  await fixture(page, "HR", "unconfirmed");
  await page.goto("/hr/jobs/job/board");
  await page.getByLabel("Chuyển bước Nguyễn An").click();
  await page.getByRole("option", { name: "Sàng lọc", exact: true }).click();
  await expect(
    page.getByRole("button", { name: "Kiểm tra lại trạng thái" }),
  ).toBeVisible();
  await expect(page.getByLabel("Chuyển bước Nguyễn An")).toHaveCount(0);
  await page.getByRole("button", { name: "Kiểm tra lại trạng thái" }).click();
  await expect(page.getByLabel("Chuyển bước Nguyễn An")).toBeVisible();
});
test("matching outage shows unknown scores while retaining recruitment actions", async ({
  page,
}) => {
  await fixture(page, "HR", "outage");
  await page.goto("/hr/jobs/job/board");
  await expect(
    page.getByText("Điểm tạm chưa tải được", { exact: true }),
  ).toBeVisible();
  await expect(page.getByText("0/100", { exact: true })).toHaveCount(0);
  await expect(page.getByLabel("Chuyển bước Nguyễn An")).toBeVisible();
});
test("matching refresh uses server batches independently of the visible filter", async ({
  page,
}) => {
  await fixture(page);
  await page.goto("/hr/jobs/job/board?q=An&minScore=90");
  const refresh = page.waitForRequest((r) =>
    r.url().includes("/board/matches/refresh"),
  );
  await page.getByRole("button", { name: "Cập nhật điểm toàn JD" }).click();
  const url = new URL((await refresh).url());
  expect(url.searchParams.get("limit")).toBe("100");
  expect(url.searchParams.has("q")).toBe(false);
  expect(url.searchParams.has("minScore")).toBe(false);
  await expect(
    page.getByText("Đã cập nhật 1/1 · 0 chưa cập nhật"),
  ).toBeVisible();
});
