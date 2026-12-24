import { test, expect, type Page } from "@playwright/test";
import { mkdir } from "node:fs/promises";
import path from "node:path";
import { gapFixtures, previewJobId } from "./gap-analysis-fixtures";

const viewports = [
  { name: "desktop", width: 1440, height: 1000 },
  { name: "tablet", width: 834, height: 1112 },
  { name: "mobile", width: 390, height: 844 },
];

const output = path.resolve("../docs/design/gap-analysis");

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
  test(`capture ${viewport.name} gap analysis with API fixtures`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await mkdir(output, { recursive: true });
    await gapFixtures(page, { target: "position" });

    await page.goto("/candidate/gap-analysis");
    await expect(page.getByRole("table").first()).toBeVisible();
    await capture(page, viewport, "01-position-selected");

    await page.goto(`/candidate/gap-analysis?jobId=${previewJobId}`);
    await expect(page.getByText("Đang xem thử theo JD").first()).toBeVisible();
    await capture(page, viewport, "02-jd-preview");

    await page.goto("/candidate/gap-analysis?jobId=empty");
    await expect(page.getByText("Bạn đã đạt mọi kỹ năng yêu cầu").first()).toBeVisible();
    await capture(page, viewport, "03-empty");
  });
}

test("không tràn ngang ở 360px", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 });
  await gapFixtures(page, { target: "position" });
  await page.goto("/candidate/gap-analysis");
  await expect(page.getByRole("table").first()).toBeVisible();
  await page.evaluate(() => document.fonts.ready);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
