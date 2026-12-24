import { expect, test } from "@playwright/test";
import { chooseOption } from "./select-menu";
import {
  FIRST_NAME,
  FIRST_USER_ID,
  HTML_NAME,
  LONG_NAME,
  NO_PATH_USER_ID,
  NO_TARGET_NAME,
  SERVER_EXPORT_FILE,
  TOO_MANY_MESSAGE,
  VERY_LONG_USER_NAME,
  skillIds,
  upskillingFixtures,
} from "./dt04-upskilling-fixtures";

/** Số dòng dữ liệu trong bảng ứng viên (không tính hàng tiêu đề). */
const bodyRows = (page: import("@playwright/test").Page) => page.getByRole("region", { name: "Danh sách ứng viên đào tạo bổ sung" }).locator("tbody tr");

test("hiển thị thẻ số, biểu đồ, bảng 20 dòng và phân trang", async ({ page }) => {
  await upskillingFixtures(page);
  await page.goto("/staff/upskilling");
  await expect(page.getByRole("group", { name: "Đang học: 17 ứng viên" })).toBeVisible();
  await expect(page.getByRole("group", { name: "Đã hoàn thành: 8 ứng viên" })).toBeVisible();
  const chartRows = page.locator("table.sr-only tbody tr");
  await expect(chartRows).toHaveCount(3);
  await expect(chartRows.nth(0)).toHaveText("Java13");
  await expect(chartRows.nth(1)).toHaveText("SQL9");
  await expect(chartRows.nth(2)).toHaveText("Docker6");
  await expect(bodyRows(page)).toHaveCount(20);
  await expect(page.getByText(/Trang 1 \/ 2/)).toBeVisible();
});

test("lọc theo lớp gửi classCode, ghi vào URL và xoá bộ lọc trả lại đủ", async ({ page }) => {
  const fx = await upskillingFixtures(page);
  await page.goto("/staff/upskilling");
  await expect(bodyRows(page)).toHaveCount(20);
  await page.getByLabel("Lớp", { exact: true }).fill("WEB-02");
  await expect(bodyRows(page)).toHaveCount(10);
  await expect(page).toHaveURL(/classCode=WEB-02/);
  expect(fx.listUrls.some((u) => u.searchParams.get("classCode") === "WEB-02")).toBe(true);
  await expect(bodyRows(page).filter({ hasText: "JAVA-01" })).toHaveCount(0);
  await page.getByRole("button", { name: "Xoá bộ lọc" }).click();
  await expect(bodyRows(page)).toHaveCount(20);
  await expect(page).not.toHaveURL(/classCode/);
  await expect(page.getByLabel("Lớp", { exact: true })).toHaveValue("");
});

test("đang ở trang 2 rồi đổi bộ lọc thì yêu cầu mới có page=1", async ({ page }) => {
  const fx = await upskillingFixtures(page);
  await page.goto("/staff/upskilling");
  await expect(bodyRows(page)).toHaveCount(20);
  await page.getByRole("button", { name: "Sau" }).click();
  await expect(page.getByText(/Trang 2 \/ 2/)).toBeVisible();
  await expect(bodyRows(page)).toHaveCount(5);
  expect(fx.listUrls.some((u) => u.searchParams.get("page") === "2")).toBe(true);
  const before = fx.listUrls.length;
  await page.getByLabel("Lớp", { exact: true }).fill("JAVA-01");
  await expect(bodyRows(page)).toHaveCount(15);
  const after = fx.listUrls.slice(before).filter((u) => u.searchParams.get("classCode") === "JAVA-01");
  expect(after.length).toBeGreaterThan(0);
  expect(after.every((u) => u.searchParams.get("page") === "1")).toBe(true);
  await expect(page.getByText(/Trang 1 \/ 1/)).toBeVisible();
});

test("lọc trạng thái và kỹ năng gửi đúng status, skillId", async ({ page }) => {
  const fx = await upskillingFixtures(page);
  await page.goto("/staff/upskilling");
  await expect(bodyRows(page)).toHaveCount(20);
  await chooseOption(page.getByLabel("Trạng thái"), "IN_PROGRESS");
  await expect.poll(() => fx.listUrls.some((u) => u.searchParams.get("status") === "IN_PROGRESS")).toBe(true);
  await expect(page).toHaveURL(/status=IN_PROGRESS/);
  await expect(page.getByLabel("Kỹ năng")).toBeEnabled();
  await chooseOption(page.getByLabel("Kỹ năng"), skillIds.DOCKER);
  await expect.poll(() => fx.listUrls.some((u) => u.searchParams.get("skillId") === skillIds.DOCKER && u.searchParams.get("status") === "IN_PROGRESS")).toBe(true);
  await expect(page).toHaveURL(new RegExp(`skillId=${skillIds.DOCKER}`));
});

test("trạng thái rỗng khi không khớp bộ lọc", async ({ page }) => {
  await upskillingFixtures(page);
  await page.goto("/staff/upskilling?classCode=KHONG-CO");
  await expect(page.getByText("Không có ứng viên nào khớp bộ lọc")).toBeVisible();
});

test("lỗi 500 hiện thông báo và Thử lại gọi lại được", async ({ page }) => {
  const fx = await upskillingFixtures(page, "STAFF", { failList: true });
  await page.goto("/staff/upskilling");
  const alert = page.getByRole("alert").filter({ hasText: "Lỗi máy chủ" });
  await expect(alert).toBeVisible();
  fx.failList = false;
  const before = fx.listUrls.length;
  await alert.getByRole("button", { name: "Thử lại" }).click();
  await expect(bodyRows(page)).toHaveCount(20);
  expect(fx.listUrls.length).toBeGreaterThan(before);
});

test("ứng viên không mục tiêu, tên dài và tên chứa HTML hiển thị an toàn", async ({ page }) => {
  await upskillingFixtures(page);
  const dialogs: string[] = [];
  page.on("dialog", (d) => {
    dialogs.push(d.message());
    void d.dismiss();
  });
  await page.goto("/staff/upskilling");
  await expect(bodyRows(page)).toHaveCount(20);
  const noTarget = bodyRows(page).filter({ hasText: NO_TARGET_NAME });
  await expect(noTarget).toContainText("Chưa đặt mục tiêu");
  await expect(noTarget).toContainText("Chưa có phân tích");
  await expect(noTarget).not.toContainText("null");
  await expect(noTarget).not.toContainText("NaN");
  const html = bodyRows(page).filter({ hasText: HTML_NAME });
  await expect(html).toHaveCount(1);
  await expect(page.locator("tbody img")).toHaveCount(0);
  // Họ tên rất dài không làm bảng tràn ngang quá vùng cuộn của nó.
  const longRow = bodyRows(page).filter({ hasText: "Nguyễn Văn Thuỷ Tiên" }).first();
  await expect(longRow.getByRole("button", { name: LONG_NAME.trim() })).toBeVisible();
  const box = await longRow.getByRole("button").first().boundingBox();
  const tableBox = await page.locator("tbody").first().boundingBox();
  expect(box!.x + box!.width).toBeLessThanOrEqual(tableBox!.x + tableBox!.width + 1);
  expect(dialogs).toEqual([]);
});

test("ngăn kéo chỉ đọc: không Ghi danh, không gọi /me, Esc/Đóng/bấm nền đều đóng", async ({ page }) => {
  const fx = await upskillingFixtures(page);
  await page.goto("/staff/upskilling");
  await expect(bodyRows(page)).toHaveCount(20);
  const nameButton = page.getByRole("button", { name: FIRST_NAME, exact: true });
  await nameButton.click();
  const drawer = page.getByRole("dialog", { name: FIRST_NAME });
  await expect(drawer).toBeVisible();
  await expect(page).toHaveURL(new RegExp(`candidate=${FIRST_USER_ID}`));
  await expect(drawer.getByText("Mục tiêu: Java Backend Fresher")).toBeVisible();
  const stepTexts = await drawer.locator("ol li, li").allTextContents();
  const joined = stepTexts.join("|");
  expect(joined.indexOf("Java nâng cao")).toBeGreaterThanOrEqual(0);
  expect(joined.indexOf("Java nâng cao")).toBeLessThan(joined.indexOf("SQL căn bản"));
  expect(joined.indexOf("SQL căn bản")).toBeLessThan(joined.indexOf("Docker căn bản"));
  await expect(drawer.getByRole("button", { name: /Ghi danh/ })).toHaveCount(0);
  await expect(drawer.getByRole("link", { name: /Tiếp tục học/ })).toHaveCount(0);
  expect(fx.meUrls).toEqual([]);
  await expect(page.locator('tr[aria-current="true"]')).toHaveCount(1);

  // Esc đóng, bỏ candidate khỏi URL, trả focus về nút tên.
  await page.keyboard.press("Escape");
  await expect(drawer).toBeHidden();
  await expect(page).not.toHaveURL(/candidate=/);
  await expect(nameButton).toBeFocused();

  // Nút Đóng.
  await nameButton.click();
  await expect(drawer).toBeVisible();
  await drawer.getByRole("button", { name: "Đóng" }).click();
  await expect(drawer).toBeHidden();
  await expect(page).not.toHaveURL(/candidate=/);

  // Bấm nền.
  await nameButton.click();
  await expect(drawer).toBeVisible();
  await page.mouse.click(10, 300);
  await expect(drawer).toBeHidden();
  await expect(page).not.toHaveURL(/candidate=/);
  expect(fx.meUrls).toEqual([]);
});

test("mở thẳng URL có candidate thì ngăn kéo mở; ứng viên 404 hiện thông báo", async ({ page }) => {
  await upskillingFixtures(page);
  await page.goto(`/staff/upskilling?candidate=${FIRST_USER_ID}`);
  await expect(page.getByRole("dialog")).toBeVisible();
  await expect(page.getByRole("dialog").getByText("Java nâng cao")).toBeVisible();
  await page.goto(`/staff/upskilling?candidate=${NO_PATH_USER_ID}`);
  await expect(page.getByRole("dialog").getByText("Ứng viên chưa có lộ trình học")).toBeVisible();
});

test("xuất Excel gửi đúng bộ lọc, tên file từ máy chủ, bấm đúp chỉ một yêu cầu", async ({ page }) => {
  const fx = await upskillingFixtures(page, "STAFF", { exportDelayMs: 500 });
  await page.goto("/staff/upskilling?classCode=JAVA-01&status=IN_PROGRESS&page=1");
  await expect(bodyRows(page).first()).toBeVisible();
  const downloadPromise = page.waitForEvent("download");
  const button = page.getByRole("button", { name: "Xuất Excel" });
  await button.dblclick();
  const download = await downloadPromise;
  expect(download.suggestedFilename()).toBe(SERVER_EXPORT_FILE);
  await expect(page.getByRole("status").filter({ hasText: "Đã xuất" })).toBeVisible();
  expect(fx.exportUrls).toHaveLength(1);
  const q = fx.exportUrls[0].searchParams;
  expect(q.get("classCode")).toBe("JAVA-01");
  expect(q.get("status")).toBe("IN_PROGRESS");
  expect(q.has("page")).toBe(false);
  expect(q.has("size")).toBe(false);
});

test("xuất Excel: 400 vượt 5000 hiện thông báo tiếng Việt của máy chủ", async ({ page }) => {
  await upskillingFixtures(page, "STAFF", { exportMode: "tooMany" });
  await page.goto("/staff/upskilling");
  await page.getByRole("button", { name: "Xuất Excel" }).click();
  await expect(page.getByRole("alert").filter({ hasText: TOO_MANY_MESSAGE })).toBeVisible();
});

test("xuất Excel: thiếu Content-Disposition vẫn tải với tên upskilling-YYYYMMDD.xlsx", async ({ page }) => {
  await upskillingFixtures(page, "STAFF", { exportMode: "noHeader" });
  await page.goto("/staff/upskilling");
  const downloadPromise = page.waitForEvent("download");
  await page.getByRole("button", { name: "Xuất Excel" }).click();
  const download = await downloadPromise;
  expect(download.suggestedFilename()).toMatch(/^upskilling-\d{8}\.xlsx$/);
});

test("menu STAFF có mục Đào tạo bổ sung", async ({ page }) => {
  await upskillingFixtures(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/staff/upskilling");
  await page.getByRole("navigation", { name: "Menu cán bộ", exact: true }).getByRole("button", { name: "Thực tập & đào tạo", exact: true }).click();
  await expect(page.getByRole("menuitem", { name: "Đào tạo bổ sung", exact: true })).toBeVisible();
});

for (const role of ["HR", "CANDIDATE"] as const) {
  test(`${role} mở /staff/upskilling bị chặn 403 và không gọi API cán bộ`, async ({ page }) => {
    const fx = await upskillingFixtures(page, role);
    await page.goto("/staff/upskilling");
    await expect(page.getByText(/403 · Không có quyền truy cập/)).toBeVisible();
    expect(fx.listUrls).toHaveLength(0);
    expect(fx.pathUrls).toHaveLength(0);
  });
}

test("xoá bộ lọc không đẩy lại giá trị lớp cũ lên URL hay API", async ({ page }) => {
  const fx = await upskillingFixtures(page);
  await page.goto("/staff/upskilling");
  await expect(bodyRows(page)).toHaveCount(20);
  await page.getByLabel("Lớp", { exact: true }).fill("WEB-02");
  await expect(page).toHaveURL(/classCode=WEB-02/);
  await expect(bodyRows(page)).toHaveCount(10);

  // Lấy mốc TRƯỚC khi bấm: yêu cầu mang classCode cũ bị đẩy lại nhanh đến đâu cũng nằm sau mốc này.
  const clearedAt = fx.listUrls.length;
  await page.getByRole("button", { name: "Xoá bộ lọc" }).click();
  await expect(page).not.toHaveURL(/classCode/);

  // Chờ cố định có chủ đích (> 400ms debounce), kiểm liên tục: classCode không được quay lại.
  const deadline = Date.now() + 900;
  while (Date.now() < deadline) {
    expect(page.url()).not.toMatch(/classCode/);
    await page.waitForTimeout(50);
  }
  expect(fx.listUrls.slice(clearedAt).filter((u) => u.searchParams.get("classCode"))).toHaveLength(0);
  await expect(page.getByLabel("Lớp", { exact: true })).toHaveValue("");
});

test("xoá bộ lọc rồi dán lại ngay đúng giá trị cũ thì bộ lọc vẫn được áp", async ({ page }) => {
  await upskillingFixtures(page);
  await page.goto("/staff/upskilling");
  await expect(bodyRows(page)).toHaveCount(20);
  const input = page.getByLabel("Lớp", { exact: true });
  await input.fill("WEB-02");
  await expect(page).toHaveURL(/classCode=WEB-02/);
  await expect(bodyRows(page)).toHaveCount(10);

  await page.getByRole("button", { name: "Xoá bộ lọc" }).click();
  await expect(page).not.toHaveURL(/classCode/);
  // Dán lại đúng giá trị cũ ngay, trong khoảng debounce 400ms.
  await input.fill("WEB-02");
  await expect(page).toHaveURL(/classCode=WEB-02/);
  await expect(bodyRows(page)).toHaveCount(10);
  // Không kiểm yêu cầu mạng: kết quả lớp WEB-02 có thể lấy từ bộ nhớ đệm TanStack Query; URL và 10 dòng là bằng chứng bộ lọc đã áp.
  await expect(input).toHaveValue("WEB-02");
});

for (const width of [1440, 1366]) {
  test(`ở ${width}px với tên cán bộ dài trang không tràn ngang và nút tài khoản STAFF nằm trong khung nhìn`, async ({ page }) => {
    await upskillingFixtures(page, "STAFF", { fullName: VERY_LONG_USER_NAME });
    await page.setViewportSize({ width, height: 900 });
    await page.goto("/staff/upskilling");
    await expect(bodyRows(page)).toHaveCount(20);
    const account = page.getByRole("button", { name: "Tài khoản cán bộ" });
    // Tên phải dài tới mức bị cắt (ba chấm), nếu không ca này không bảo vệ gì.
    const clipped = await account.locator(".hr-account-name").evaluate((el) => el.scrollWidth > el.clientWidth);
    expect(clipped).toBe(true);
    const overflow = await page.evaluate(() => ({ scroll: document.documentElement.scrollWidth, inner: innerWidth }));
    expect(overflow.scroll).toBeLessThanOrEqual(overflow.inner);
    const box = await account.boundingBox();
    expect(box).not.toBeNull();
    expect(box!.x).toBeGreaterThanOrEqual(0);
    expect(box!.x + box!.width).toBeLessThanOrEqual(width);
  });
}
