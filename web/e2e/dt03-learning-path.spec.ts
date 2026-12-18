import { expect, test } from "@playwright/test";
import { courseSuggestionsFixtures } from "./course-suggestions-fixtures";
import { historyItem, learningPathFixtures, pathCourses, pathSkillIds } from "./learning-path-fixtures";

const PAGE = "/candidate/learning-path";
const enrollButton = (name: string) => ({ name: `Ghi danh khoá ${name}` });

test("chưa có lộ trình: hiện nút Tạo lộ trình, bấm đúp chỉ một POST, rồi thấy ba bước theo thứ tự", async ({ page }) => {
  const fixture = await learningPathFixtures(page, { initial: "none" });
  await page.goto(PAGE);

  const create = page.getByRole("button", { name: "Tạo lộ trình", exact: true });
  await expect(create).toBeVisible();
  await create.dblclick();

  const headings = page.locator("ol h3");
  await expect(headings).toHaveText(["OOP", "REST API", "Docker"]);
  expect(fixture.createCalls()).toBe(1);
  const steps = page.locator("ol > li");
  await expect(steps.nth(0).getByText("Bắt buộc")).toBeVisible();
  await expect(page.getByText("Bắt buộc")).toHaveCount(1);
});

test("Ghi danh gửi đúng body, bấm đúp chỉ một body, bước sang Đang học", async ({ page }) => {
  const fixture = await learningPathFixtures(page, { initial: "active" });
  await page.goto(PAGE);

  const button = page.getByRole("button", enrollButton(pathCourses.REST_API.name));
  await button.dblclick();

  const row = page.locator("ol > li").nth(1);
  await expect(row.getByText("Đang học", { exact: true })).toBeVisible();
  expect(fixture.enrollBodies).toEqual([{ lmsCourseId: pathCourses.REST_API.id, skillId: pathSkillIds.REST_API }]);
  await expect(button).toHaveCount(0);
});

test("409 và 503 khi ghi danh hiện thông báo tiếng Việt, nút bấm lại được", async ({ page }) => {
  const conflict = await learningPathFixtures(page, { initial: "active", enrollResult: "conflict" });
  await page.goto(PAGE);
  const button = page.getByRole("button", enrollButton(pathCourses.OOP.name));
  await button.click();
  await expect(page.getByText("Bạn đã ghi danh khoá này")).toBeVisible();
  await expect(button).toBeEnabled();
  expect(conflict.enrollBodies).toHaveLength(1);
});

test("503 khi ghi danh hiện thông báo LMS, nút bấm lại được", async ({ page }) => {
  const fixture = await learningPathFixtures(page, { initial: "active", enrollResult: "unavailable" });
  await page.goto(PAGE);
  const button = page.getByRole("button", enrollButton(pathCourses.OOP.name));
  await button.click();
  await expect(page.getByText("LMS tạm thời không phản hồi, thử lại sau")).toBeVisible();
  await expect(button).toBeEnabled();
  await button.click();
  await expect.poll(() => fixture.enrollBodies.length).toBe(2);
});

test("Cập nhật tiến độ: bước sang Hoàn thành và phần trăm tăng", async ({ page }) => {
  await learningPathFixtures(page, { initial: "active" });
  await page.goto(PAGE);

  await expect(page.getByText("Tiến độ lộ trình 0/3 bước (0%)")).toBeVisible();
  await page.getByRole("button", enrollButton(pathCourses.OOP.name)).click();
  const row = page.locator("ol > li").nth(0);
  await expect(row.getByText("Đang học", { exact: true })).toBeVisible();

  await page.getByRole("button", { name: "Cập nhật tiến độ" }).click();
  await expect(row.getByText("Hoàn thành", { exact: true })).toBeVisible();
  await expect(page.getByText("Tiến độ lộ trình 1/3 bước (33%)")).toBeVisible();
});

test("radar hiện chú giải Hiện tại/Yêu cầu và bảng số đủ kỹ năng", async ({ page }) => {
  await learningPathFixtures(page, { initial: "active" });
  await page.goto(PAGE);

  await expect(page.getByRole("img", { name: "Radar kỹ năng: hiện tại so với yêu cầu" })).toBeVisible();
  await expect(page.locator("ul").filter({ hasText: "Hiện tại" }).filter({ hasText: "Yêu cầu" }).first()).toBeVisible();
  const rows = page.locator("table tbody tr");
  await expect(rows).toHaveCount(4);
  for (const name of ["OOP", "REST API", "Testing", "Docker"]) {
    await expect(rows.filter({ hasText: name }).first()).toBeVisible();
  }
});

test("radar null hiện thông báo, các bước vẫn hiện", async ({ page }) => {
  await learningPathFixtures(page, { initial: "active", radar: "null" });
  await page.goto(PAGE);

  await expect(page.getByText("Chưa tải được dữ liệu radar, vui lòng thử lại sau")).toBeVisible();
  await expect(page.locator("ol h3")).toHaveText(["OOP", "REST API", "Docker"]);
  await expect(page.locator("table")).toHaveCount(0);
});

test("synced=false hiện thông báo chưa đồng bộ nhưng không chặn trang", async ({ page }) => {
  await learningPathFixtures(page, { initial: "active", synced: false });
  await page.goto(PAGE);

  await expect(page.getByText("Chưa đồng bộ được với LMS, tiến độ có thể chưa mới nhất")).toBeVisible();
  await expect(page.locator("ol h3")).toHaveText(["OOP", "REST API", "Docker"]);
  await expect(page.getByRole("button", enrollButton(pathCourses.OOP.name))).toBeEnabled();
});

test("100% bước và readiness 60: banner hoàn thành, kỹ năng còn thiếu, nút Tạo lộ trình mới gọi POST", async ({ page }) => {
  const fixture = await learningPathFixtures(page, { initial: "complete", readinessCurrent: 60 });
  await page.goto(PAGE);

  await expect(page.getByText("Bạn đã hoàn thành lộ trình")).toBeVisible();
  const banner = page.getByRole("status").filter({ hasText: "Bạn đã hoàn thành lộ trình" });
  await expect(banner.getByText("Bạn vẫn còn kỹ năng chưa đạt mức yêu cầu")).toBeVisible();
  await expect(banner.getByRole("listitem")).toHaveText(["OOP", "REST API", "Testing"]);
  await expect(page.getByText("Chưa có khoá bù")).toBeVisible();

  await page.getByRole("button", { name: "Tạo lộ trình mới" }).click();
  await expect.poll(() => fixture.createCalls()).toBe(1);
  await expect(page.getByText("Bạn đã hoàn thành lộ trình")).toHaveCount(0);
});

test("readiness 100 thì không có nút Tạo lộ trình mới", async ({ page }) => {
  await learningPathFixtures(page, { initial: "complete", readinessCurrent: 100 });
  await page.goto(PAGE);

  await expect(page.getByText("Bạn đã hoàn thành lộ trình")).toBeVisible();
  await expect(page.getByRole("button", { name: "Tạo lộ trình mới" })).toHaveCount(0);
});

test("100% bước nhưng readiness chưa tính được: không khẳng định còn thiếu, không có nút Tạo lộ trình mới", async ({ page }) => {
  await learningPathFixtures(page, { initial: "complete", readinessCurrent: null });
  await page.goto(PAGE);

  await expect(page.getByText("Bạn đã hoàn thành lộ trình")).toBeVisible();
  await expect(page.getByText("Chưa tính được mức sẵn sàng hiện tại")).toBeVisible();
  await expect(page.getByText("Bạn vẫn còn kỹ năng chưa đạt")).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Tạo lộ trình mới" })).toHaveCount(0);
});

test("createResult noSteps hiện lỗi và nút còn bấm được", async ({ page }) => {
  const fixture = await learningPathFixtures(page, { initial: "complete", readinessCurrent: 60, createResult: "noSteps" });
  await page.goto(PAGE);

  const button = page.getByRole("button", { name: "Tạo lộ trình mới" });
  await button.click();
  await expect(page.getByText("Không còn khoá học nào để lập lộ trình cho mục tiêu này")).toBeVisible();
  await expect(button).toBeEnabled();
  await button.click();
  await expect.poll(() => fixture.createCalls()).toBe(2);
});

test("sau khi đổi mục tiêu (GET 404) lịch sử hiện mục đã lưu trữ", async ({ page }) => {
  await learningPathFixtures(page, { initial: "none", history: [historyItem] });
  await page.goto(PAGE);

  await expect(page.getByText("Bạn chưa có lộ trình học")).toBeVisible();
  await page.getByText("Lịch sử lộ trình", { exact: true }).click();
  await expect(page.getByText("Frontend Fresher")).toBeVisible();
  await expect(page.getByText("Hoàn thành 2/3 bước")).toBeVisible();
});

test("lịch sử rỗng hiện Chưa có lộ trình cũ", async ({ page }) => {
  await learningPathFixtures(page, { initial: "none", history: [] });
  await page.goto(PAGE);

  await page.getByText("Lịch sử lộ trình", { exact: true }).click();
  await expect(page.getByText("Chưa có lộ trình cũ")).toBeVisible();
});

test("TARGET_NOT_SET hiện liên kết Chọn mục tiêu", async ({ page }) => {
  await learningPathFixtures(page, { targetNotSet: true });
  await page.goto(PAGE);

  await expect(page.getByText("Bạn chưa chọn mục tiêu")).toBeVisible();
  await expect(page.getByRole("link", { name: "Chọn mục tiêu" })).toHaveAttribute("href", "/candidate/gap-analysis");
});

test("menu: mục Lộ trình của tôi dẫn tới /candidate/learning-path", async ({ page }) => {
  // Trang gợi ý khoá học cần API gợi ý của DT-02.
  await courseSuggestionsFixtures(page);
  await page.goto("/candidate/course-suggestions");

  await page.getByRole("button", { name: "Menu phát triển" }).click();
  await page.getByRole("menuitem", { name: "Lộ trình của tôi" }).click();
  await expect(page).toHaveURL(/\/candidate\/learning-path$/);
  await expect(page.getByRole("heading", { level: 1, name: "Lộ trình của tôi" })).toBeVisible();
});

test("course-suggestions: bấm Xem lộ trình của tôi tới trang lộ trình", async ({ page }) => {
  // Trang gợi ý khoá học cần API gợi ý của DT-02.
  await courseSuggestionsFixtures(page);
  await page.goto("/candidate/course-suggestions");

  await page.getByRole("button", { name: "Xem lộ trình của tôi" }).click();
  await expect(page).toHaveURL(/\/candidate\/learning-path$/);
});

test("390px: không tràn ngang", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await learningPathFixtures(page, { initial: "complete", readinessCurrent: 60, history: [historyItem] });
  await page.goto(PAGE);

  await expect(page.getByText("Bạn đã hoàn thành lộ trình")).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
