import { expect, test, type Locator } from "@playwright/test";
import {
  skillComparisonFixtures,
  skillComparisonItems,
} from "./dg02-skill-comparison-fixtures";

const PAGE = "/candidate/skill-comparison";

/** Đọc giá trị style.left trực tiếp trên phần tử HTML. */
async function readStyleLeft(locator: Locator): Promise<string> {
  return locator.evaluate((el) => (el as HTMLElement).style.left);
}

/** Đọc giá trị style.width trực tiếp trên phần tử HTML. */
async function readStyleWidth(locator: Locator): Promise<string> {
  return locator.evaluate((el) => (el as HTMLElement).style.width);
}

test("đặt đúng vị trí vạch tự đánh giá và chiều rộng thanh điểm đo theo phần trăm", async ({
  page,
}) => {
  await skillComparisonFixtures(page);
  await page.goto(PAGE);

  await expect(page.getByTestId("comparison-legend")).toBeVisible();

  const expectedTickLeft: Array<[code: string, left: string]> = [
    ["JAVA", "70%"],
    ["SQL", "90%"],
    ["GIT", "20%"],
    ["TESTING", "0%"],
    ["SPRING_BOOT", "100%"],
    ["AGILE", "0%"],
    ["HTML_CSS", "82.5%"],
  ];

  for (const [code, expectedLeft] of expectedTickLeft) {
    const tick = page
      .getByTestId(`comparison-row-${code}`)
      .getByTestId("comparison-self-tick");
    await expect(tick).toBeVisible();
    expect(await readStyleLeft(tick)).toBe(expectedLeft);
  }

  await expect(
    page
      .getByTestId("comparison-row-REACTJS")
      .getByTestId("comparison-self-tick"),
  ).toHaveCount(0);

  const javaBar = page
    .getByTestId("comparison-row-JAVA")
    .getByTestId("comparison-measured-bar");
  await expect(javaBar).toBeVisible();
  expect(await readStyleWidth(javaBar)).toBe("82%");

  const testingBar = page
    .getByTestId("comparison-row-TESTING")
    .getByTestId("comparison-measured-bar");
  await expect(testingBar).toHaveCount(1);
  expect(await readStyleWidth(testingBar)).toBe("0%");

  const htmlCssBar = page
    .getByTestId("comparison-row-HTML_CSS")
    .getByTestId("comparison-measured-bar");
  await expect(htmlCssBar).toBeVisible();
  expect(await readStyleWidth(htmlCssBar)).toBe("55.5%");
});

test("hiển thị nhãn độ lệch đúng chiều và ẩn nhãn khi khớp hoặc lệch đúng biên 15", async ({
  page,
}) => {
  await skillComparisonFixtures(page);
  await page.goto(PAGE);

  for (const code of ["SQL", "SPRING_BOOT", "HTML_CSS"]) {
    const flag = page
      .getByTestId(`comparison-row-${code}`)
      .getByTestId("comparison-flag");
    await expect(flag).toBeVisible();
    await expect(flag).toHaveText("Tự đánh giá cao hơn thực tế");
  }

  for (const code of ["GIT", "AGILE"]) {
    const flag = page
      .getByTestId(`comparison-row-${code}`)
      .getByTestId("comparison-flag");
    await expect(flag).toBeVisible();
    await expect(flag).toHaveText("Tự đánh giá thấp hơn thực tế");
  }

  for (const code of ["JAVA", "TESTING", "DOCKER", "REACTJS"]) {
    await expect(
      page.getByTestId(`comparison-row-${code}`).getByTestId("comparison-flag"),
    ).toHaveCount(0);
  }
});

test("kỹ năng chưa có điểm đo hiện ghi chú chưa có dữ liệu đo và không vẽ thanh hay vạch", async ({
  page,
}) => {
  await skillComparisonFixtures(page);
  await page.goto(PAGE);

  const reactRow = page.getByTestId("comparison-row-REACTJS");
  await expect(reactRow).toBeVisible();

  const noData = reactRow.getByTestId("comparison-no-data");
  await expect(noData).toBeVisible();
  await expect(noData).toHaveText("Chưa có dữ liệu đo");

  await expect(reactRow.getByTestId("comparison-measured-bar")).toHaveCount(0);
  await expect(reactRow.getByTestId("comparison-self-tick")).toHaveCount(0);
  await expect(
    reactRow.getByText("Tự đánh giá: 50", { exact: true }),
  ).toBeVisible();
});

test("điểm đo bằng 0 vẫn vẽ thanh và vạch, không hiện ghi chú chưa có dữ liệu đo", async ({
  page,
}) => {
  await skillComparisonFixtures(page);
  await page.goto(PAGE);

  const testingRow = page.getByTestId("comparison-row-TESTING");
  await expect(testingRow).toBeVisible();

  const bar = testingRow.getByTestId("comparison-measured-bar");
  const tick = testingRow.getByTestId("comparison-self-tick");

  await expect(bar).toHaveCount(1);
  expect(await readStyleWidth(bar)).toBe("0%");
  await expect(tick).toBeVisible();
  expect(await readStyleLeft(tick)).toBe("0%");

  await expect(testingRow.getByTestId("comparison-no-data")).toHaveCount(0);
  await expect(testingRow.getByText("Chưa có dữ liệu đo")).toHaveCount(0);
});

test("hiển thị độ lệch có dấu cộng và dấu trừ Unicode U+2212", async ({
  page,
}) => {
  await skillComparisonFixtures(page);
  await page.goto(PAGE);

  const sqlRow = page.getByTestId("comparison-row-SQL");
  const gitRow = page.getByTestId("comparison-row-GIT");

  await expect(sqlRow.getByText("Lệch: +30", { exact: true })).toBeVisible();
  await expect(
    gitRow.getByText("Lệch: \u221240", { exact: true }),
  ).toBeVisible();
  await expect(gitRow.getByText("Lệch: -40", { exact: true })).toHaveCount(0);
});

test("danh sách rỗng hiện lời nhắc và liên kết tới trang tự đánh giá", async ({
  page,
}) => {
  await skillComparisonFixtures(page, { mode: "empty" });
  await page.goto(PAGE);

  const emptyState = page.getByTestId("comparison-empty");
  await expect(emptyState).toBeVisible();

  const ctaLink = emptyState.locator("a", { hasText: "Tự đánh giá ngay" });
  await expect(ctaLink).toBeVisible();
  await expect(ctaLink).toHaveAttribute("href", "/candidate/self-assessment");

  await expect(page.locator('[data-testid^="comparison-row-"]')).toHaveCount(0);
});

test("lỗi 503 hiện cảnh báo kèm nút Thử lại và tải lại được sau khi phục hồi", async ({
  page,
}) => {
  const fixture = await skillComparisonFixtures(page, { mode: "unavailable" });
  await page.goto(PAGE);

  await expect(
    page
      .getByRole("alert")
      .filter({ hasText: "Dịch vụ tạm thời không khả dụng" }),
  ).toBeVisible();
  const retryButton = page.getByRole("button", { name: "Thử lại" });
  await expect(retryButton).toBeVisible();
  expect(fixture.calls).toBe(1);

  fixture.recover();
  await retryButton.click();

  await expect(page.getByTestId("comparison-row-JAVA")).toBeVisible();
  expect(fixture.calls).toBe(2);
});

test("giữ nguyên thứ tự các dòng kỹ năng theo đúng thứ tự backend trả về", async ({
  page,
}) => {
  await skillComparisonFixtures(page);
  await page.goto(PAGE);

  await expect(page.getByTestId("comparison-row-JAVA")).toBeVisible();

  const renderedTestIds = await page
    .locator('[data-testid^="comparison-row-"]')
    .evaluateAll((elements) =>
      elements.map((el) => el.getAttribute("data-testid")),
    );

  expect(renderedTestIds).toEqual(
    skillComparisonItems.map((item) => `comparison-row-${item.skill.code}`),
  );
});

test("hiển thị đầy đủ thanh và vạch trên màn hình 390x844 mà không cuộn ngang", async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await skillComparisonFixtures(page);
  await page.goto(PAGE);

  const sqlRow = page.getByTestId("comparison-row-SQL");
  await expect(sqlRow).toBeVisible();
  await expect(sqlRow.getByTestId("comparison-measured-bar")).toBeVisible();
  await expect(sqlRow.getByTestId("comparison-self-tick")).toBeVisible();

  const fitsViewport = await page.evaluate(
    () => document.documentElement.scrollWidth <= window.innerWidth,
  );
  expect(fitsViewport).toBe(true);
});
