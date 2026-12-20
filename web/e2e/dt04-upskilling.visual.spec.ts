import { test, expect, type Page } from "@playwright/test";
import { mkdir } from "node:fs/promises";
import path from "node:path";
import { FIRST_NAME, upskillingFixtures } from "./dt04-upskilling-fixtures";

const viewports = [
  { name: "desktop", width: 1440, height: 1000 },
  { name: "tablet", width: 834, height: 1112 },
  { name: "mobile", width: 390, height: 844 },
];

// Chỉ ghi vào thư mục DT-04, không đụng ảnh của task khác.
const output = path.resolve("../docs/api/screenshots/DT-04");
const PAGE = "/staff/upskilling";

const bodyRows = (page: Page) => page.getByRole("region", { name: "Danh sách ứng viên đào tạo bổ sung" }).locator("tbody tr");

async function capture(page: Page, viewport: { name: string; width: number }, state: string) {
  await page.evaluate(() => document.fonts.ready);
  await page.addStyleTag({ content: "nextjs-portal { display: none !important; }" });
  // Nhãn báo ảnh dùng dữ liệu API giả.
  await page.evaluate((width) => {
    let label = document.getElementById("fixture-capture-label");
    if (!label) { label = document.createElement("div"); label.id = "fixture-capture-label"; document.body.append(label); }
    label.textContent = `API fixture · ${width}px`;
    label.style.cssText = "position:fixed;top:8px;left:50%;transform:translateX(-50%);z-index:1000;background:#18233a;color:white;padding:3px 8px;border-radius:4px;font:11px/16px sans-serif;pointer-events:none";
  }, viewport.width);
  // Kiểm không tràn ngang ở vùng nội dung chính. Thanh đầu trang của khung STAFF hiện tràn ~81px ở 1440px
  // (lỗi bố cục khung dùng chung, ngoài phạm vi DT-04) nên không đưa vào điều kiện kiểm.
  expect(await page.evaluate(() => {
    const main = document.querySelector("main");
    if (!main) return false;
    return main.scrollWidth <= main.clientWidth && main.getBoundingClientRect().right <= innerWidth;
  })).toBe(true);
  await page.screenshot({ path: path.join(output, `${viewport.name}-${state}.png`), animations: "disabled" });
  if (viewport.name === "desktop") {
    await page.screenshot({ path: path.join(output, `${viewport.name}-${state}-full.png`), fullPage: true, animations: "disabled" });
  }
}

async function open(page: Page, viewport: { width: number; height: number }) {
  await page.setViewportSize(viewport);
  await mkdir(output, { recursive: true });
}

for (const viewport of viewports) {
  test(`chụp màn Đào tạo bổ sung ${viewport.name} với API fixture`, async ({ page }) => {
    await open(page, viewport);

    // 01: tổng quan
    await upskillingFixtures(page);
    await page.goto(PAGE);
    await expect(page.getByRole("group", { name: "Đang học: 17 ứng viên" })).toBeVisible();
    await expect(bodyRows(page)).toHaveCount(20);
    await capture(page, viewport, "01-tong-quan");

    // 02: lọc theo lớp
    await page.getByLabel("Lớp", { exact: true }).fill("WEB-02");
    await expect(bodyRows(page)).toHaveCount(10);
    await capture(page, viewport, "02-loc-theo-lop");

    // 03: ngăn kéo lộ trình
    const drawerPage = await page.context().newPage();
    await open(drawerPage, viewport);
    await upskillingFixtures(drawerPage);
    await drawerPage.goto(PAGE);
    await expect(bodyRows(drawerPage)).toHaveCount(20);
    await drawerPage.getByRole("button", { name: FIRST_NAME, exact: true }).click();
    const drawer = drawerPage.getByRole("dialog", { name: FIRST_NAME });
    await expect(drawer.getByText("Java nâng cao")).toBeVisible();
    await capture(drawerPage, viewport, "03-ngan-keo-lo-trinh");

    // 04: rỗng
    const emptyPage = await page.context().newPage();
    await open(emptyPage, viewport);
    await upskillingFixtures(emptyPage);
    await emptyPage.goto(`${PAGE}?classCode=KHONG-CO`);
    await expect(emptyPage.getByText("Không có ứng viên nào khớp bộ lọc")).toBeVisible();
    await capture(emptyPage, viewport, "04-rong");

    // 05: lỗi 500
    const errorPage = await page.context().newPage();
    await open(errorPage, viewport);
    await upskillingFixtures(errorPage, "STAFF", { failList: true });
    await errorPage.goto(PAGE);
    const alert = errorPage.getByRole("alert").filter({ hasText: "Lỗi máy chủ" });
    await expect(alert.getByRole("button", { name: "Thử lại" })).toBeVisible();
    await alert.scrollIntoViewIfNeeded();
    await capture(errorPage, viewport, "05-loi");

    // 06: sau khi xuất Excel
    const exportPage = await page.context().newPage();
    await open(exportPage, viewport);
    await upskillingFixtures(exportPage);
    await exportPage.goto(`${PAGE}?classCode=JAVA-01`);
    await expect(bodyRows(exportPage)).toHaveCount(15);
    const download = exportPage.waitForEvent("download");
    await exportPage.getByRole("button", { name: "Xuất Excel" }).click();
    await download;
    await expect(exportPage.getByRole("status").filter({ hasText: /Đã xuất \d+ ứng viên/ })).toBeVisible();
    await capture(exportPage, viewport, "06-xuat-excel");
  });
}
