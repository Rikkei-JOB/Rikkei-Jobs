import { test, expect, type Page } from "@playwright/test";

const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,PUT,DELETE,OPTIONS" };
const GEMINI = "https://generativelanguage.googleapis.com/v1beta";
const initial = {
  providerName: "Gemini", baseUrl: GEMINI, model: "gemini-3.1-flash-lite", temperature: 0.7, maxTokens: 300, dailyLimitPerUser: 30, enabled: true,
  updatedBy: null, updatedAt: "2026-12-30T00:00:00Z", keyStorageReady: true, keyLast4: "a1B2" as string | null,
};

async function open(page: Page, overrides: Partial<typeof initial> = {}, rejectWith?: string) {
  const user = { id: "admin", fullName: "Quản trị", email: "admin@example.test", role: "ADMIN", companyId: null, mustChangePassword: false };
  const saves: Record<string, unknown>[] = [];
  let config = { ...initial, ...overrides };
  await page.addInitScript(u => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user: u }, version: 0 })), user);
  await page.route("**/api/v1/**", route => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    if (path.endsWith("/auth/me")) return route.fulfill({ headers: cors, json: user });
    if (!path.endsWith("/admin/ai-config")) return route.fulfill({ headers: cors, json: {} });
    if (request.method() === "PUT") {
      const { apiKey, ...rest } = request.postDataJSON();
      saves.push({ apiKey, ...rest });
      if (rejectWith) return route.fulfill({ status: 400, headers: cors, json: { code: "BAD_REQUEST", message: rejectWith } });
      config = { ...config, ...rest, keyLast4: apiKey ? apiKey.slice(-4) : config.keyLast4 };
    }
    return route.fulfill({ headers: cors, json: config });
  });
  await page.goto("/admin/ai-config");
  const field = (name: string) => page.getByLabel(name, { exact: true });
  await expect(field("Nhà cung cấp AI")).toBeVisible();
  return { saves, provider: field("Nhà cung cấp AI"), model: field("Mô hình AI"), url: page.getByLabel(/^Địa chỉ API/), key: field("API key"), save: page.getByRole("button", { name: "Lưu cấu hình" }) };
}

test("Gõ hãng quen thì tự điền địa chỉ, bắt nhập model và key mới", async ({ page }) => {
  const f = await open(page);
  await expect(page.getByText(/••••a1B2/)).toBeVisible();
  await f.provider.fill("groq");
  await expect(f.url).toHaveValue("https://api.groq.com/openai/v1");
  await expect(f.model).toHaveValue("");
  await expect(page.getByText(/Chưa có API key/)).toBeVisible();
  await page.screenshot({ path: "test-results/ai05-provider.png", fullPage: true });
  await f.save.click();
  expect(f.saves).toHaveLength(0);

  await f.model.fill("openai/gpt-oss-120b");
  await f.key.fill("synthetic-key-zz99");
  await f.save.click();
  await expect(page.getByRole("status").filter({ hasText: "Đã lưu" })).toBeVisible();
  expect(f.saves[0]).toMatchObject({ providerName: "groq", baseUrl: "https://api.groq.com/openai/v1", model: "openai/gpt-oss-120b", apiKey: "synthetic-key-zz99" });
  await expect(f.key).toHaveValue("");
  await expect(page.getByText(/••••zz99/)).toBeVisible();
});

test("Hãng lạ tự gõ địa chỉ; gõ lại hãng đang dùng thì trả model và giữ key", async ({ page }) => {
  const f = await open(page);
  await f.provider.fill("Hãng của tôi");
  await expect(f.url).toHaveValue("");
  await f.url.fill("https://api.example.test/v1");
  await f.provider.fill("Hãng khác");
  await expect(f.url).toHaveValue("https://api.example.test/v1");

  await f.provider.fill("Gemini");
  await expect(f.url).toHaveValue(GEMINI);
  await expect(f.model).toHaveValue("gemini-3.1-flash-lite");
  await expect(page.getByText(/••••a1B2/)).toBeVisible();

  await f.provider.fill("Mock");
  await expect(f.url).toHaveCount(0);
  await f.save.click();
  await expect.poll(() => f.saves.length).toBe(1);
});

test("Chỉ dán key thì tự điền phần còn lại; key lạ thì nhắc kiểm tra", async ({ page }) => {
  const f = await open(page);
  await f.key.fill("gsk_synthetic-key-zz99");
  await expect(f.provider).toHaveValue("Groq");
  await expect(f.url).toHaveValue("https://api.groq.com/openai/v1");
  await expect(f.model).toHaveValue("openai/gpt-oss-120b");
  await expect(page.getByText(/Đây là key của Groq/)).toBeVisible();
  await page.screenshot({ path: "test-results/ai05-paste-key.png", fullPage: true });
  await f.save.click();
  await expect.poll(() => f.saves.length).toBe(1);
  expect(f.saves[0]).toMatchObject({ providerName: "Groq", model: "openai/gpt-oss-120b", apiKey: "gsk_synthetic-key-zz99" });

  // Key Groq không đi theo khi đổi sang hãng khác.
  await f.key.fill("gsk_synthetic-key-zz99");
  await f.provider.fill("OpenAI");
  await expect(f.key).toHaveValue("");

  // Key lạ: không đoán, giữ key khi gõ tiếp hãng.
  await f.key.fill("sk-synthetic-unknown");
  await expect(page.getByText(/Không nhận ra hãng/)).toBeVisible();
  await f.provider.fill("DeepSeek");
  await expect(f.key).toHaveValue("sk-synthetic-unknown");
});

test("Nhà cung cấp từ chối thì báo lỗi và giữ nội dung đã nhập", async ({ page }) => {
  const f = await open(page, {}, "API key sai. Chưa lưu.");
  await f.key.fill("synthetic-key-zz99");
  await f.save.click();
  await expect(page.getByRole("alert").filter({ hasText: "API key sai. Chưa lưu." })).toBeVisible();
  await expect(f.key).toHaveValue("synthetic-key-zz99");
});

test("Thiếu khoá mã hoá thì khoá ô key; mobile không tràn ngang", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 900 });
  const f = await open(page, { keyStorageReady: false, keyLast4: null });
  await expect(page.getByText(/chưa đặt AI_KEY_ENCRYPTION_KEY/)).toBeVisible();
  await expect(f.key).toBeDisabled();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
