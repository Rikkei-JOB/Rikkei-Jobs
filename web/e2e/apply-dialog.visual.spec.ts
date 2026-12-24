import { test, expect } from "@playwright/test";
import { mkdir } from "node:fs/promises";
import path from "node:path";
import { careerFixtures, reactJob } from "./candidate-career-fixtures";
import { jobId } from "./ut01-fixtures";

for (const viewport of [{ name: "desktop", width: 1440, height: 1000 }, { name: "tablet", width: 834, height: 1112 }, { name: "mobile", width: 390, height: 844 }, { name: "narrow", width: 360, height: 640 }]) {
  test(`application popup ${viewport.name} fixture screenshots`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await careerFixtures(page);
    await page.route("**/profile/uploaded-cvs", route => route.fulfill({ headers: { "Access-Control-Allow-Origin": "*" }, json: [{ id: "50000000-0000-0000-0000-000000000001", name: "CV Nguyễn Văn An — Kỹ sư phát triển phần mềm.pdf", sizeBytes: 185312, createdAt: "2026-11-26T01:00:00Z" }] }));
    await page.goto(`/candidate/jobs/${jobId}`);
    const applyButton = page.getByRole("article", { name: reactJob.title }).getByRole("button", { name: "Ứng tuyển", exact: true });
    await applyButton.click();
    const output = path.resolve("../docs/design/apply-dialog"); await mkdir(output, { recursive: true });
    await page.evaluate(() => document.fonts.ready);
    await page.addStyleTag({ content: "nextjs-portal { display: none !important; }" });
    await page.evaluate(() => { const label = document.createElement("div"); label.textContent = "Dữ liệu kiểm thử · API fixture"; label.style.cssText = "position:fixed;top:0;left:0;z-index:1000;background:#18233a;color:white;padding:2px 8px;font:11px/16px sans-serif"; document.body.append(label); });
    async function capture(state: string) {
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      const box = await page.getByRole("button", { name: "Gửi ứng tuyển", exact: true }).boundingBox();
      expect(box!.y + box!.height).toBeLessThanOrEqual(viewport.height);
      await page.screenshot({ path: path.join(output, `${viewport.name}-${state}.png`), animations: "disabled" });
    }
    await page.getByRole("radio", { name: "CV Backend", exact: true }).check(); await capture("system");
    await page.getByRole("tab", { name: "CV đã tải" }).click(); await page.getByRole("radio").check(); await capture("saved");
    await page.getByRole("tab", { name: "Tải CV mới" }).click();
    await page.getByLabel("Chọn tệp CV").setInputFiles({ name: "CV Nguyễn.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-fixture") }); await capture("upload");
    await page.keyboard.press("Escape"); await expect(applyButton).toBeFocused();
  });
}
