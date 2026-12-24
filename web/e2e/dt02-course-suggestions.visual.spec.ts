import { test, expect, type Page } from "@playwright/test";
import { mkdir } from "node:fs/promises";
import path from "node:path";
import { courseSuggestionsFixtures } from "./course-suggestions-fixtures";

const viewports = [
  { name: "desktop", width: 1440, height: 1000 },
  { name: "tablet", width: 834, height: 1112 },
  { name: "mobile", width: 390, height: 844 },
];

const output = path.resolve("../docs/design/course-suggestions");
const PAGE = "/candidate/course-suggestions";

async function capture(page: Page, viewport: { name: string; width: number }, state: string) {
  await page.evaluate(() => document.fonts.ready);
  await page.addStyleTag({ content: "nextjs-portal { display: none !important; }" });
  await page.evaluate(width => {
    let label = document.getElementById("fixture-capture-label");
    if (!label) { label = document.createElement("div"); label.id = "fixture-capture-label"; document.body.append(label); }
    label.textContent = `API fixture · ${width}px`;
    label.style.cssText = "position:fixed;top:8px;left:50%;transform:translateX(-50%);z-index:1000;background:#18233a;color:white;padding:3px 8px;border-radius:4px;font:11px/16px sans-serif;pointer-events:none";
  }, viewport.width);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.screenshot({ path: path.join(output, `${viewport.name}-${state}.png`), animations: "disabled" });
  await page.screenshot({ path: path.join(output, `${viewport.name}-${state}-full.png`), fullPage: true, animations: "disabled" });
}

for (const viewport of viewports) {
  test(`capture ${viewport.name} course suggestions with API fixtures`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await mkdir(output, { recursive: true });
    await courseSuggestionsFixtures(page);

    await page.goto(PAGE);
    await expect(page.getByRole("heading", { level: 3, name: "OOP", exact: true })).toBeVisible();
    await expect(page.getByText("Bạn chưa ghi danh khoá nào")).toBeVisible();
    await capture(page, viewport, "01-suggestions");

    const learning = await page.context().newPage();
    await learning.setViewportSize(viewport);
    await courseSuggestionsFixtures(learning, { initial: "progress", orphanEnrollment: true });
    await learning.goto(PAGE);
    await expect(learning.getByText("Đang học 45%").first()).toBeVisible();
    await capture(learning, viewport, "02-in-progress");
    await learning.getByRole("button", { name: "Cập nhật tiến độ" }).click();
    await expect(learning.getByText("Hoàn thành (điểm 80)").first()).toBeVisible();
    await capture(learning, viewport, "03-completed");

    const failed = await page.context().newPage();
    await failed.setViewportSize(viewport);
    await courseSuggestionsFixtures(failed, { suggestionsStatus: 503 });
    await failed.goto(PAGE);
    await expect(failed.getByText("Dịch vụ tạm thời không khả dụng")).toBeVisible();
    await capture(failed, viewport, "04-error-503");
  });
}
