import { test, expect } from "@playwright/test";
import { courseSuggestionsFixtures, orphanCourseName, skillIds, springCourseId, springCourseName } from "./course-suggestions-fixtures";

const PAGE = "/candidate/course-suggestions";
const enrollButton = (name: string) => ({ name: `Ghi danh khoá ${name}` });

test("hiện bốn kỹ năng, khoá và bài học gợi ý, cấp độ tiếng Việt", async ({ page }) => {
  await courseSuggestionsFixtures(page);
  await page.goto(PAGE);

  for (const name of ["OOP", "REST API", "Testing", "Docker"]) {
    await expect(page.getByRole("heading", { level: 3, name, exact: true })).toBeVisible();
  }
  for (const course of ["Java nâng cao", springCourseName, "Docker căn bản"]) {
    await expect(page.getByText(course, { exact: true }).first()).toBeVisible();
  }
  await expect(page.getByText("Bài 5: Xây dựng REST controller")).toBeVisible();
  await expect(page.getByText("Chưa có khoá gợi ý")).toHaveCount(1);
  await expect(page.getByLabel("Cấp độ khoá học: Cơ bản – Tốt").first()).toBeVisible();
  await expect(page.getByText("Cơ bản – Tốt").first()).toBeVisible();
});

test("ghi danh gửi đúng body, khoá nút và hiện Đã ghi danh, bấm đúp chỉ một body", async ({ page }) => {
  const fixture = await courseSuggestionsFixtures(page);
  await page.goto(PAGE);

  const button = page.getByRole("button", enrollButton(springCourseName));
  // Bấm đúp cùng một nhịp (hai click sát nhau): ref-guard đồng bộ phải chặn request thứ hai.
  await button.dblclick();

  await expect(page.getByText("Đã ghi danh", { exact: true }).first()).toBeVisible();
  expect(fixture.enrollBodies).toEqual([{ lmsCourseId: springCourseId, skillId: skillIds.REST_API }]);
  await expect(button).toHaveCount(0);
});

test("409 hiện thông báo đã ghi danh", async ({ page }) => {
  await courseSuggestionsFixtures(page, { enrollResult: "conflict" });
  await page.goto(PAGE);

  await page.getByRole("button", enrollButton(springCourseName)).click();
  await expect(page.getByText("Bạn đã ghi danh khoá này")).toBeVisible();
});

test("503 khi ghi danh hiện thông báo LMS và nút bấm lại được", async ({ page }) => {
  const fixture = await courseSuggestionsFixtures(page, { enrollResult: "unavailable" });
  await page.goto(PAGE);

  const button = page.getByRole("button", enrollButton(springCourseName));
  await button.click();
  await expect(page.getByText("LMS tạm thời không phản hồi, thử lại sau")).toBeVisible();
  await expect(button).toBeEnabled();
  await button.click();
  await expect.poll(() => fixture.enrollBodies.length).toBe(2);
});

test("Cập nhật tiến độ hiện Hoàn thành (điểm 80)", async ({ page }) => {
  const fixture = await courseSuggestionsFixtures(page, { initial: "progress" });
  await page.goto(PAGE);
  await expect(page.getByText("Đang học 45%").first()).toBeVisible();

  await page.getByRole("button", { name: "Cập nhật tiến độ" }).click();

  await expect(page.getByText("Hoàn thành (điểm 80)").first()).toBeVisible();
  expect(fixture.refreshCalls).toBe(1);
  await expect(page.getByText("Chưa cập nhật chỉ số, thử lại sau")).toHaveCount(0);
});

test("chỉ số chưa đồng bộ thì hiện Chưa cập nhật chỉ số, thử lại sau", async ({ page }) => {
  await courseSuggestionsFixtures(page, { initial: "enrolled", refreshResult: "unsynced" });
  await page.goto(PAGE);

  await page.getByRole("button", { name: "Cập nhật tiến độ" }).click();

  await expect(page.getByText("Hoàn thành (điểm 80)").first()).toBeVisible();
  await expect(page.getByText("Chưa cập nhật chỉ số, thử lại sau").first()).toBeVisible();
});

test("refresh không khả dụng hiện lỗi và không đổi trạng thái", async ({ page }) => {
  const fixture = await courseSuggestionsFixtures(page, { initial: "progress", refreshResult: "unavailable" });
  await page.goto(PAGE);
  await expect(page.getByText("Đang học 45%").first()).toBeVisible();

  await page.getByRole("button", { name: "Cập nhật tiến độ" }).click();

  await expect(page.getByText("LMS tạm thời không phản hồi, thử lại sau")).toBeVisible();
  expect(fixture.refreshCalls).toBe(1);
  await expect(page.getByText("Đang học 45%").first()).toBeVisible();
  await expect(page.getByText("Hoàn thành (điểm 80)")).toHaveCount(0);
});

test("khối Khoá đã ghi danh liệt kê cả khoá không còn trong gợi ý", async ({ page }) => {
  await courseSuggestionsFixtures(page, { initial: "enrolled", orphanEnrollment: true });
  await page.goto(PAGE);

  const section = page.locator("section").filter({ has: page.getByRole("heading", { name: "Khoá đã ghi danh" }) });
  await expect(section.getByText(springCourseName)).toBeVisible();
  await expect(section.getByText(orphanCourseName)).toBeVisible();
  // Khoá mồ côi không nằm trong phần gợi ý.
  await expect(page.locator("article").getByText(orphanCourseName)).toHaveCount(0);
});

test("chưa chọn mục tiêu thì hiện lời nhắc và liên kết Chọn mục tiêu", async ({ page }) => {
  await courseSuggestionsFixtures(page, { target: "none" });
  await page.goto(PAGE);

  await expect(page.getByText("Bạn chưa chọn mục tiêu")).toBeVisible();
  await expect(page.getByRole("link", { name: "Chọn mục tiêu" })).toHaveAttribute("href", "/candidate/gap-analysis");
});

test("503 gợi ý hiện cảnh báo và Thử lại, không báo đã đạt mọi kỹ năng", async ({ page }) => {
  await courseSuggestionsFixtures(page, { suggestionsStatus: 503 });
  await page.goto(PAGE);

  await expect(page.getByText("Dịch vụ tạm thời không khả dụng")).toBeVisible();
  await expect(page.getByRole("button", { name: "Thử lại" }).first()).toBeVisible();
  await expect(page.getByText("đã đạt mọi kỹ năng")).toHaveCount(0);
});

test("danh sách gợi ý rỗng hiện Bạn đã đạt mọi kỹ năng yêu cầu", async ({ page }) => {
  await courseSuggestionsFixtures(page, { emptyItems: true });
  await page.goto(PAGE);

  await expect(page.getByText("Bạn đã đạt mọi kỹ năng yêu cầu")).toBeVisible();
  await expect(page.locator("article")).toHaveCount(0);
});

test("màn hình 390 px không bị tràn ngang", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await courseSuggestionsFixtures(page, { initial: "progress", orphanEnrollment: true });
  await page.goto(PAGE);

  await expect(page.getByRole("heading", { level: 3, name: "OOP", exact: true })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
