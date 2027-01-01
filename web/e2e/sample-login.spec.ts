import { expect, test } from "@playwright/test";

const directory = "**/auth/dev/sample-users**";
const candidates = Array.from({ length: 1000 }, (_, index) => ({
  lmsUserId: "lms-sample-demo-candidate-" + String(index + 1).padStart(4, "0"),
  fullName: "Nguyễn Minh Anh " + (index + 1),
  email: "candidate-" + (index + 1) + "@sample.rikkeijobs.test",
  role: "CANDIDATE",
}));

test("protected sign-in never fetches or renders the account list", async ({ page }) => {
  test.skip(process.env.NEXT_PUBLIC_LMS_MOCK !== "protected", "Requires protected LMS");
  const calls: string[] = [];
  await page.route("**/auth/dev/**", route => {
    calls.push(route.request().url());
    return route.abort();
  });
  await page.route("**/auth/demo/sso", route =>
    route.fulfill({ status: 401, json: { message: "Không thể đăng nhập." } }));
  await page.goto("/login");
  await page.getByLabel("Mã LMS").fill(candidates[0].lmsUserId);
  await page.getByLabel("Mật khẩu được cấp").fill("fixture");
  await page.getByRole("button", { name: "Đăng nhập bằng LMS", exact: true }).click();
  await expect(page.getByText("Không thể đăng nhập.")).toBeVisible();
  await expect(page.getByText("Nguyễn Văn An")).toHaveCount(0);
  expect(calls).toEqual([]);
});

test.describe("local LMS picker", () => {
  test.skip(process.env.NEXT_PUBLIC_LMS_MOCK !== "true", "Requires the local LMS picker");

  test("pages through active users, filters on the server and sends only the selected ID", async ({ page }) => {
    await page.route(directory, async route => {
      const params = new URL(route.request().url()).searchParams;
      const offset = Number(params.get("page")) * 20;
      const selected = params.get("role") === "MENTOR" && params.get("q") === "0021" && params.get("scenario") === "DG";
      const result = selected
        ? [{ ...candidates[20], role: "MENTOR", fullName: "Mentor Nguyễn" }]
        : params.get("q") ? [] : candidates;
      await route.fulfill({ json: { items: result.slice(offset, offset + 20), total: result.length } });
    });
    await page.goto("/login");
    await expect(page.getByText("20 / 1000")).toBeVisible();
    await expect(page.getByRole("button", { name: /Đăng nhập bằng Nguyễn Minh Anh/ })).toHaveCount(20);
    await page.getByRole("button", { name: "Trang sau" }).click();
    await expect(page.getByText(candidates[20].lmsUserId)).toBeVisible();
    await page.getByLabel("Mã LMS").fill("0021");
    await expect(page.getByText("Không tìm thấy tài khoản phù hợp.")).toBeVisible();
    await page.getByLabel("Kịch bản").fill("DG");
    await page.getByRole("combobox", { name: "Vai trò" }).click();
    await page.getByRole("option", { name: "Mentor" }).click();
    const ticketRoute = "**/auth/dev/sso-ticket";
    await page.route(ticketRoute, route => route.fulfill({ status: 401, json: { message: "Tài khoản đã ngừng hoạt động." } }));
    const request = page.waitForRequest(ticketRoute);
    await page.getByRole("button", { name: /Đăng nhập bằng Mentor Nguyễn/ }).click();
    expect((await request).postDataJSON()).toEqual({ lmsUserId: candidates[20].lmsUserId });
    await expect(page.getByText("Tài khoản đã ngừng hoạt động.")).toBeVisible();
  });

  test("disabled directory preserves all six original choices", async ({ page }) => {
    await page.route(directory, route => route.fulfill({ status: 404, json: {} }));
    await page.goto("/login");
    for (const name of ["Nguyễn Văn An", "Trần Thị Bình", "Lê Minh Châu", "Phạm Quốc Dũng", "Hoàng Thu Hà", "Đỗ Thanh Hải"]) {
      await expect(page.getByRole("button", { name: "Đăng nhập bằng " + name })).toBeVisible();
    }
    await expect(page.getByLabel("Mã LMS")).toHaveCount(0);
  });

  test("loading, error and retry are distinct from an empty page", async ({ page }) => {
    let release!: () => void;
    const ready = new Promise<void>(resolve => { release = resolve; });
    let failed = false;
    await page.route(directory, async route => {
      await ready;
      if (failed) return route.fulfill({ json: { items: [], total: 0 } });
      failed = true;
      await route.fulfill({ status: 500, json: {} });
    });
    await page.goto("/login");
    await expect(page.getByText("Đang tải tài khoản…")).toBeVisible();
    release();
    await page.getByRole("button", { name: "Thử lại" }).click();
    await expect(page.getByText("Không tìm thấy tài khoản phù hợp.")).toBeVisible();
  });

  test("stays within the viewport and offers keyboard navigation", async ({ page }, testInfo) => {
    await page.route(directory, route =>
      route.fulfill({ json: { items: candidates.slice(0, 20), total: candidates.length } }));
    await page.goto("/login");
    await expect(page.getByText("20 / 1000")).toBeVisible();
    for (const [width, height] of [[1440, 1000], [834, 1112], [390, 844], [360, 800]]) {
      await page.setViewportSize({ width, height });
      await page.evaluate(() => document.fonts.ready);
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
      await page.screenshot({ path: testInfo.outputPath("fixture-" + width + ".png"), fullPage: true });
    }
    await page.getByLabel("Mã LMS").focus();
    await page.keyboard.press("Tab");
    await expect(page.getByRole("combobox", { name: "Vai trò" })).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page.getByRole("option", { name: "Mentor" })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("combobox", { name: "Vai trò" })).toBeFocused();
  });
});
