import { test, expect } from "@playwright/test";
import { boardFixtures, reactJob } from "./candidate-career-fixtures";
import { gapFixtures, javaPositionId, previewJobId } from "./gap-analysis-fixtures";

const PAGE = "/candidate/gap-analysis";

test("chưa chọn mục tiêu thì hiện lời nhắc và 4 vị trí để chọn", async ({ page }) => {
  await gapFixtures(page);
  await page.goto(PAGE);

  await expect(page.getByText("Bạn chưa chọn mục tiêu", { exact: false })).toBeVisible();
  await expect(page.getByRole("radio")).toHaveCount(4);
  // Bỏ qua vùng thông báo rỗng của Next.js; chỉ cần không có cảnh báo lỗi có nội dung.
  await expect(page.getByRole("alert").filter({ hasText: /\S/ })).toHaveCount(0);
});

test("chọn Java Backend Fresher thì lưu mục tiêu và hiện bảng khoảng thiếu", async ({ page }) => {
  const fixture = await gapFixtures(page);
  await page.goto(PAGE);

  await page.getByRole("radio", { name: /Java Backend Fresher/ }).click({ force: true });

  await expect.poll(() => fixture.putBodies).toEqual([{ positionId: javaPositionId }]);
  const table = page.getByRole("table");
  await expect(table).toBeVisible();
  for (const name of ["Kỹ năng", "Yêu cầu", "Hiện tại", "Thiếu", "Ưu tiên"]) {
    await expect(table.getByRole("columnheader", { name, exact: true })).toBeVisible();
  }
  await expect(table.getByRole("cell", { name: "20,88" })).toBeVisible();
  await expect(page.getByRole("progressbar", { name: "Mức sẵn sàng" })).toHaveAttribute("aria-valuenow", "57");
  await expect(page.getByRole("radio", { name: /Java Backend Fresher/ })).toBeChecked();
});

test("xem thử theo JD không lưu, chỉ lưu khi bấm Đặt làm mục tiêu", async ({ page }) => {
  const fixture = await gapFixtures(page);
  await page.goto(`${PAGE}?jobId=${previewJobId}`);

  await expect(page.getByText("Đang xem thử theo JD")).toBeVisible();
  expect(fixture.putBodies).toEqual([]);
  expect(fixture.analysisRequests.some((url) => url.searchParams.get("jobId") === previewJobId)).toBe(true);

  await page.getByRole("button", { name: "Đặt làm mục tiêu" }).click();

  await expect.poll(() => fixture.putBodies).toEqual([{ jobId: previewJobId }]);
  await expect(page.getByText("Đang xem thử theo JD")).toHaveCount(0);
  await expect(page).not.toHaveURL(/jobId=/);
});

test("JD không còn kỹ năng thiếu thì hiện lời chúc mừng và không có bảng", async ({ page }) => {
  await gapFixtures(page);
  await page.goto(`${PAGE}?jobId=empty`);

  await expect(page.getByText("Bạn đã đạt mọi kỹ năng yêu cầu")).toBeVisible();
  await expect(page.getByRole("table")).toHaveCount(0);
});

test("lỗi 503 hiện cảnh báo và nút Thử lại, không báo đã đạt mọi kỹ năng", async ({ page }) => {
  await gapFixtures(page, { target: "position", failAnalysis: true });
  await page.goto(PAGE);

  await expect(page.getByText("Dịch vụ tạm thời không khả dụng")).toBeVisible();
  await expect(page.getByRole("button", { name: "Thử lại" })).toBeVisible();
  await expect(page.getByText("Bạn đã đạt mọi kỹ năng yêu cầu")).toHaveCount(0);
});

test("JD xem thử không tồn tại thì báo không tìm thấy và có đường quay lại", async ({ page }) => {
  await gapFixtures(page, { jobMissing: true });
  await page.goto(`${PAGE}?jobId=${previewJobId}`);

  await expect(page.getByText("Không tìm thấy JD")).toBeVisible();
  await expect(page.getByRole("link", { name: "Quay lại phân tích mục tiêu" })).toBeVisible();
});

test("mục tiêu đã lưu là JD không còn thì hướng dẫn chọn vị trí khác và phục hồi khi chọn", async ({ page }) => {
  const fixture = await gapFixtures(page, { target: "job", jobMissing: true });
  await page.goto(PAGE);

  await expect(page.getByText("Không tìm thấy JD")).toBeVisible();
  await expect(page.getByText("Hãy chọn một vị trí mục tiêu khác ở trên")).toBeVisible();
  await expect(page.getByRole("link", { name: "Quay lại phân tích mục tiêu" })).toHaveCount(0);

  await page.getByRole("radio", { name: /Java Backend Fresher/ }).click({ force: true });

  await expect.poll(() => fixture.putBodies).toEqual([{ positionId: javaPositionId }]);
  await expect(page.getByRole("table")).toBeVisible();
  await expect(page.getByText("Không tìm thấy JD")).toHaveCount(0);
});

test("nút Phân tích so với JD này dẫn tới trang phân tích, khách không thấy nút", async ({ page }) => {
  await boardFixtures(page);

  await page.goto(`/candidate/jobs/${reactJob.id}`);
  await expect(page.getByRole("heading", { level: 1, name: reactJob.title })).toBeVisible();
  await page.getByRole("button", { name: "Phân tích so với JD này" }).click();
  await expect(page).toHaveURL(/\/candidate\/gap-analysis\?jobId=/);

  const guest = await page.context().browser()!.newContext();
  const guestPage = await guest.newPage();
  await boardFixtures(guestPage, { signedIn: false });
  await guestPage.goto(new URL(`/jobs/${reactJob.id}`, page.url()).href);
  await expect(guestPage.getByRole("heading", { level: 1, name: reactJob.title })).toBeVisible();
  await expect(guestPage.getByRole("region", { name: "Mức phù hợp" })).toBeVisible();
  await expect(guestPage.getByText("Phân tích so với JD này")).toHaveCount(0);
  await guest.close();
});

test("màn hình 360 px không bị tràn ngang khi có bảng", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 });
  await gapFixtures(page, { target: "position" });
  await page.goto(PAGE);

  await expect(page.getByRole("table")).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
