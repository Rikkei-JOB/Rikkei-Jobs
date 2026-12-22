import { expect, test, type BrowserContext } from "@playwright/test";

const first = "96b58c28-a5a7-42da-82ec-2e32ad221473";
const second = "8942f341-e11c-4ad9-8530-8ec8e279aa75";
const criterionId = "24d14e1f-aaeb-4d33-aaaa-cf1103aa9ab8";
const otherReference = "web-00000000-0000-4000-8000-000000000004";
const tokenA = "a".repeat(43);
const tokenB = "b".repeat(43);
const expired = "c".repeat(43);
const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,OPTIONS",
};

async function fixtures(context: BrowserContext, sent = new Set<string>()) {
  await context.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const method = request.method();
    const respond = (json: unknown, status = 200) => route.fulfill({ status, json, headers });
    if (method === "OPTIONS") return route.fulfill({ status: 204, headers });
    if (path.endsWith("/evaluate/redeem")) {
      const { token } = request.postDataJSON();
      if (token === expired) return respond({ code: "EVALUATION_LINK_EXPIRED" }, 410);
      if (token !== tokenA && token !== tokenB) return respond({ code: "EVALUATION_LINK_INVALID" }, 404);
      if (request.headers().authorization === "Bearer " + otherReference) {
        return respond({ code: "EVALUATION_ACCOUNT_MISMATCH" }, 409);
      }
      const evaluationId = token === tokenA ? first : second;
      return respond({
        evaluationId,
        candidateName: "Nguyễn Minh An",
        batchCode: token === tokenA ? "IOC-JB-2026-09" : "IOC-JB-2026-12",
        status: sent.has(evaluationId) ? "SUBMITTED" : "DRAFT",
        accessToken: "scoped-" + evaluationId,
        expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
      });
    }
    const match = path.match(/\/evaluations\/([^/]+)(\/submit)?$/);
    if (!match) return respond({}, 404);
    const id = match[1];
    if (request.headers().authorization !== "Bearer scoped-" + id) return respond({}, 401);
    if (match[2] && method === "POST") sent.add(id);
    const criteria = [{ criterionId, description: "Viết mã Java rõ ràng", skillCode: "JAVA", weight: 1 }];
    return respond({
      id,
      criteria,
      status: sent.has(id) ? "SUBMITTED" : "DRAFT",
      overallComment: sent.has(id) ? "Hoàn thành tốt đề tài." : "",
      scores: sent.has(id) ? [{ criterionId, score: 90, comment: "Nắm vững Java." }] : [],
    });
  });
}

test("mở đúng phiếu cùng thực tập sinh ở hai đợt và giữ phiên khi tải lại", async ({ page, context }) => {
  await fixtures(context);
  await page.goto("/evaluate/" + tokenA);
  await expect(page).toHaveURL("/evaluate/form/" + first);
  await expect(page.getByText("IOC-JB-2026-09")).toBeVisible();
  await expect(page.getByText("Nguyễn Minh An")).toBeVisible();
  await page.reload();
  await expect(page.getByLabel("Điểm JAVA")).toBeEditable();

  await page.goto("/evaluate/" + tokenB);
  await expect(page).toHaveURL("/evaluate/form/" + second);
  await expect(page.getByText("IOC-JB-2026-12")).toBeVisible();
});

test("link sửa hoặc hết hạn hiện hướng dẫn liên hệ cán bộ", async ({ page, context }) => {
  await fixtures(context);
  for (const token of ["d".repeat(43), expired]) {
    await page.goto("/evaluate/" + token);
    await expect(page.getByRole("main").getByRole("alert")).toContainText("Vui lòng liên hệ cán bộ");
  }
});

test("gửi rồi mở lại cùng link trong trình duyệt mới ở chế độ chỉ xem", async ({ page, browser, context }) => {
  const sent = new Set<string>();
  await fixtures(context, sent);
  await page.goto("/evaluate/" + tokenA);
  await page.getByLabel("Điểm JAVA").fill("90");
  await page.getByRole("button", { name: "Gửi đánh giá" }).click();
  await page.getByRole("button", { name: "Gửi phiếu", exact: true }).click();
  await expect(page.getByText("Đã gửi · Chỉ xem")).toBeVisible();

  const fresh = await browser.newContext();
  try {
    await fixtures(fresh, sent);
    const reopened = await fresh.newPage();
    await reopened.goto(new URL("/evaluate/" + tokenA, page.url()).toString());
    await expect(reopened.getByText("Đã gửi · Chỉ xem")).toBeVisible();
    await expect(reopened.getByRole("button", { name: "Gửi đánh giá" })).toHaveCount(0);
    await expect(reopened.getByText("90 / 100")).toBeVisible();
  } finally {
    await fresh.close();
  }
});

test("tài khoản khác thấy lỗi và giữ nguyên phiên đăng nhập", async ({ page, context }) => {
  await fixtures(context);
  await page.addInitScript((reference) => {
    const user = { id: "other-account", role: "MENTOR", fullName: "Mentor khác", email: "mentor@example.test" };
    localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { reference, user }, version: 0 }));
  }, otherReference);
  await page.goto("/evaluate/" + tokenA);
  await expect(page.getByRole("main").getByRole("alert")).toContainText("đang đăng nhập bằng tài khoản khác");
  await expect.poll(() => page.evaluate(() => JSON.parse(localStorage.getItem("rikkei-jobs-auth")!).state))
    .toEqual(expect.objectContaining({ reference: otherReference, user: expect.objectContaining({ id: "other-account" }) }));
});
