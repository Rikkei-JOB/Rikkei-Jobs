import { expect, test } from "@playwright/test";

// Requires the local LMS overlay and the real Jobs gateway. No intercepted API calls.
test.skip(process.env.NEXT_PUBLIC_LMS_MOCK !== "portal" || process.env.LMS_LOCAL_E2E !== "1",
  "Start the local LMS demo first (mock/README.md)");
test.use({ trace: "off" });

test("LMS validates a sample account, then Jobs accepts the ticket once", async ({ page, request }, testInfo) => {
  test.setTimeout(120_000);
  const lms = new URL(process.env.NEXT_PUBLIC_LMS_LOGIN_URL!);
  const api = new URL(process.env.NEXT_PUBLIC_API_URL!);
  for (const url of [lms, api]) expect(["localhost", "127.0.0.1"]).toContain(url.hostname);
  await page.goto("/login");
  await page.getByRole("button", { name: "Đăng nhập bằng LMS" }).click();
  await expect(page.locator("#account")).toBeVisible();
  expect(new URL(page.url()).origin).toBe(lms.origin);
  for (const width of [1366, 375]) {
    await page.setViewportSize({ width, height: 812 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
    await page.screenshot({ path: testInfo.outputPath(`campus-${width}.png`), fullPage: true });
  }
  const submit = page.getByRole("button", { name: "Đăng nhập và tiếp tục" });
  await submit.click();
  await expect(page.locator("#account-error")).toBeVisible();
  await page.locator("#account").fill("candidate1@rikkeijobs.test");
  await page.locator("#password").fill("incorrect");
  await submit.click();
  await expect(page.getByRole("alert")).toContainText("chưa đúng");
  await page.locator("#password").fill("DemoCampus!2026");
  await page.locator("#remember").check();
  const exchange = page.waitForResponse(r => r.url() === api.href + "/auth/sso" && r.request().method() === "POST");
  await submit.click();
  const response = await exchange;
  expect(response.status()).toBe(200);
  const body = response.request().postDataJSON();
  expect(Object.keys(body)).toEqual(["ticket"]);
  expect((await response.json()).user.role).toBe("CANDIDATE");
  await expect(page).toHaveURL("/", { timeout: 30_000 });
  const replay = await request.post(response.url(), { data: body });
  expect([400, 401, 409]).toContain(replay.status());
  const log = await (await request.get(new URL("/mock/requests", lms).href)).text();
  expect(log).not.toContain(body.ticket);
  expect(log).not.toContain("DemoCampus!2026");
  await page.goto("/login");
  await page.getByRole("button", { name: "Đăng nhập bằng LMS" }).click();
  await expect(page.locator("#email")).toHaveText("candidate1@rikkeijobs.test");
  await page.locator("#change").click();
  await expect(page.locator("#account")).toBeVisible();
  await page.locator("#account").fill("lms-mt-001");
  await page.locator("#password").fill("DemoCampus!2026");
  await submit.click();
  await expect(page).toHaveURL(/\/mentor(?:\/.*)?$/, { timeout: 30_000 });
});

test("Jobs rejects unsolicited LMS callbacks before exchanging a ticket", async ({ page }) => {
  let exchanges = 0;
  page.on("request", req => { if (req.url().endsWith("/auth/sso")) exchanges++; });
  await page.goto("/sso-callback#ticket=" + "a".repeat(32) + "&state=" + "b".repeat(32));
  await expect(page.getByText(/Phiên đăng nhập LMS không khớp/)).toBeVisible();
  await expect(page).toHaveURL("/sso-callback");
  expect(exchanges).toBe(0);
});
