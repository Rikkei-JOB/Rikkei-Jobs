import { test, expect, type Locator, type Page } from "@playwright/test";

/** Mở trang thử và đợi CKEditor dựng xong vùng soạn (lần đầu dev server biên dịch CKEditor khá lâu). */
async function openPlayground(page: Page): Promise<Locator> {
  await page.goto("/dev/rich-text");
  const editor = page.getByRole("textbox", { name: "Mô tả thử" });
  await expect(editor).toBeVisible({ timeout: 60_000 });
  await expect(editor).toHaveAttribute("contenteditable", "true");
  return editor;
}

test.describe("UI-02 rich text", () => {
  test.describe.configure({ timeout: 120_000 });

  test("typing and bold produce html", async ({ page }) => {
    const editor = await openPlayground(page);
    const raw = page.getByTestId("raw-output");

    await editor.click();
    await page.keyboard.type("Xin chào ");
    await page.keyboard.press("Control+B");
    await page.keyboard.type("đậm");
    await expect(raw).toContainText("<strong>");

    await page.getByRole("button", { name: /Bulleted List|Danh sách/ }).first().click();
    await expect(raw).toContainText("<ul>");
    await expect(raw).toContainText(/<li[ >]/);

    await page.keyboard.press("Control+Z");
    await expect(raw).not.toContainText("<ul>");
  });

  test("empty editor emits empty string", async ({ page }) => {
    const editor = await openPlayground(page);
    const raw = page.getByTestId("raw-output");

    await editor.click();
    await page.keyboard.type("abc");
    await expect(raw).toContainText("abc");

    await page.keyboard.press("Control+A");
    await page.keyboard.press("Backspace");
    await expect.poll(async () => ((await raw.textContent()) ?? "").trim()).toBe("");
  });

  test("pasting hostile html is stripped", async ({ page }) => {
    const editor = await openPlayground(page);
    const raw = page.getByTestId("raw-output");

    await editor.click();
    await editor.evaluate((el) => {
      const dt = new DataTransfer();
      dt.setData(
        "text/html",
        '<p>ok</p><script>window.__xss=1</script><img src=x onerror="window.__xss=1"><h1>to</h1><a href="javascript:window.__xss=1">x</a>',
      );
      el.dispatchEvent(new ClipboardEvent("paste", { clipboardData: dt, bubbles: true, cancelable: true }));
    });

    await expect(raw).toContainText("ok");
    const html = (await raw.textContent()) ?? "";
    expect(html).not.toContain("<script");
    expect(html).not.toContain("<img");
    expect(html).not.toContain("onerror");
    expect(html).not.toContain("<h1");
    expect(html).not.toContain("javascript:");
    expect(await page.evaluate(() => (window as unknown as { __xss?: number }).__xss)).toBeUndefined();
  });

  test("legacy plain text opens as paragraphs and is not dirty", async ({ page }) => {
    const editor = await openPlayground(page);

    await page.getByTestId("btn-legacy").click();
    await expect(editor).toContainText("Dòng một");
    await expect(editor).toContainText("Dòng hai");
    await expect(page.getByTestId("dirty-flag")).toHaveText("false");
  });

  test("view renders legacy text safely", async ({ page }) => {
    await openPlayground(page);

    await page.getByTestId("btn-legacy").click();
    const view = page.getByTestId("live-view");
    await expect(view.locator("p", { hasText: "Dòng một" })).toBeVisible();
    await expect(view.locator("p", { hasText: "Dòng hai" })).toBeVisible();
    await expect(view.locator("script")).toHaveCount(0);
  });

  test("view sanitizes hostile html", async ({ page }) => {
    await openPlayground(page);

    await page.getByTestId("btn-evil").click();
    const view = page.getByTestId("live-view");
    await expect(view).toContainText("An toàn");
    await expect(view.locator("script")).toHaveCount(0);
    await expect(view.locator("img")).toHaveCount(0);
    await expect(view.locator("[onerror]")).toHaveCount(0);
    const hrefs = await view.locator("a").evaluateAll((els) => els.map((a) => a.getAttribute("href") ?? ""));
    for (const href of hrefs) expect(href).not.toContain("javascript:");
    expect(await page.evaluate(() => (window as unknown as { __xss?: number }).__xss)).toBeUndefined();
  });

  test("counter, disabled and invalid states", async ({ page }) => {
    const editor = await openPlayground(page);

    await editor.click();
    await page.keyboard.type("a".repeat(101));
    await expect(page.getByText("101/100")).toBeVisible();

    await page.getByTestId("btn-invalid").click();
    await expect(editor).toHaveAttribute("aria-invalid", "true");

    await page.getByTestId("btn-disabled").click();
    await expect(editor).toHaveAttribute("contenteditable", "false");
  });
});
