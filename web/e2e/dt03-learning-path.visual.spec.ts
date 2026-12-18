import { test, expect, type Page } from "@playwright/test";
import { mkdir } from "node:fs/promises";
import path from "node:path";
import { historyItem, learningPathFixtures } from "./learning-path-fixtures";

const viewports = [
  { name: "desktop", width: 1440, height: 1000 },
  { name: "tablet", width: 834, height: 1112 },
  { name: "mobile", width: 390, height: 844 },
];

const output = path.resolve("../docs/screenshots/DT-03");
const PAGE = "/candidate/learning-path";

async function capture(page: Page, viewport: { name: string; width: number }, state: string) {
  await page.evaluate(() => document.fonts.ready);
  await page.addStyleTag({ content: "nextjs-portal { display: none !important; }" });
  await page.evaluate((width) => {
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
  test(`capture ${viewport.name} learning path with API fixtures`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await mkdir(output, { recursive: true });

    // 01: đang học (DONE, DOING, TODO)
    await learningPathFixtures(page, {
      initial: "active",
      stepStatuses: ["DONE", "DOING", "TODO"],
      synced: true,
      history: [historyItem],
    });
    await page.goto(PAGE);
    await expect(page.locator("ol h3")).toHaveText(["OOP", "REST API", "Docker"]);
    await expect(page.getByRole("img", { name: "Radar kỹ năng: hiện tại so với yêu cầu" })).toBeVisible();
    await capture(page, viewport, "01-lo-trinh");

    // 02: hoàn thành
    const complete = await page.context().newPage();
    await complete.setViewportSize(viewport);
    await learningPathFixtures(complete, { initial: "complete", readinessCurrent: 60 });
    await complete.goto(PAGE);
    await expect(complete.getByText("Bạn đã hoàn thành lộ trình")).toBeVisible();
    await expect(complete.getByRole("button", { name: "Tạo lộ trình mới" })).toBeVisible();
    await capture(complete, viewport, "02-hoan-thanh");

    // 03: chưa có lộ trình, có lịch sử
    const none = await page.context().newPage();
    await none.setViewportSize(viewport);
    await learningPathFixtures(none, { initial: "none", history: [historyItem] });
    await none.goto(PAGE);
    await expect(none.getByText("Bạn chưa có lộ trình học")).toBeVisible();
    await none.getByText("Lịch sử lộ trình", { exact: true }).click();
    await expect(none.getByText("Frontend Fresher")).toBeVisible();
    await capture(none, viewport, "03-chua-co-lo-trinh");

    // 04: radar không tải được
    const noRadar = await page.context().newPage();
    await noRadar.setViewportSize(viewport);
    await learningPathFixtures(noRadar, { initial: "active", radar: "null", readinessCurrent: null, synced: false });
    await noRadar.goto(PAGE);
    await expect(noRadar.getByText("Chưa tải được dữ liệu radar, vui lòng thử lại sau")).toBeVisible();
    await expect(noRadar.getByText("Chưa đồng bộ được với LMS, tiến độ có thể chưa mới nhất")).toBeVisible();
    await capture(noRadar, viewport, "04-radar-khong-tai-duoc");
  });
}
