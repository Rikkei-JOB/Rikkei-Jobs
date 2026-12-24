import { expect, test, type Page } from "@playwright/test";
import {
  defaultSkills,
  defaultTemplate,
  selfAssessmentFixtures,
} from "./dg02-self-assessment-fixtures";

const PAGE = "/candidate/self-assessment";

/** Điền đủ điểm hợp lệ cho 5 kỹ năng của mẫu mặc định. */
async function fillDefaultScores(page: Page) {
  const sampleScores = [70, 75, 80, 85, 90];
  for (let i = 0; i < defaultSkills.length; i += 1) {
    await page
      .getByRole("slider", { name: `Điểm kỹ năng ${defaultSkills[i].name}` })
      .fill(String(sampleScores[i]));
  }
}

test("mẫu mặc định cho chấm điểm 0 và 100, cắt ghi chú và gửi đúng payload", async ({
  page,
}) => {
  const fixture = await selfAssessmentFixtures(page);
  await page.goto(PAGE);

  await expect(
    page.getByRole("heading", { name: "Khung đánh giá mặc định" }),
  ).toBeVisible();
  await expect(page.getByText(/chưa có mục tiêu/i)).toBeVisible();
  await expect(page.getByRole("slider")).toHaveCount(5);

  // Chấm điểm 0 bằng ô số, điểm 100 và các điểm khác bằng cả thanh trượt lẫn ô số.
  await page
    .getByRole("spinbutton", {
      name: "Nhập điểm kỹ năng Lập trình hướng đối tượng",
    })
    .fill("0");
  await page
    .getByRole("slider", {
      name: "Điểm kỹ năng Cấu trúc dữ liệu và giải thuật",
    })
    .fill("75");
  await page.getByRole("slider", { name: "Điểm kỹ năng SQL" }).fill("100");
  await page
    .getByRole("slider", { name: "Điểm kỹ năng Giao tiếp" })
    .fill("80");
  await page
    .getByRole("spinbutton", { name: "Nhập điểm kỹ năng Làm việc nhóm" })
    .fill("65");

  await page
    .getByRole("textbox", {
      name: "Ghi chú kỹ năng Lập trình hướng đối tượng",
    })
    .fill("   Mới làm quen các khái niệm cơ bản   ");

  await page.getByRole("button", { name: "Gửi tự đánh giá" }).click();

  const successAlert = page.getByTestId("submit-success");
  await expect(successAlert).toBeVisible();
  await expect(successAlert).toContainText(/16 tháng 12/);

  expect(fixture.postBodies).toEqual([
    {
      templateId: defaultTemplate.templateId,
      scores: [
        {
          skillId: defaultSkills[0].skillId,
          score: 0,
          note: "Mới làm quen các khái niệm cơ bản",
        },
        { skillId: defaultSkills[1].skillId, score: 75 },
        { skillId: defaultSkills[2].skillId, score: 100 },
        { skillId: defaultSkills[3].skillId, score: 80 },
        { skillId: defaultSkills[4].skillId, score: 65 },
      ],
    },
  ]);
  for (const item of fixture.postBodies[0].scores.slice(1)) {
    expect("note" in item).toBe(false);
  }
});

test("mẫu theo mục tiêu hiển thị Java Backend Fresher và đúng 3 thanh trượt", async ({
  page,
}) => {
  await selfAssessmentFixtures(page, { template: "target" });
  await page.goto(PAGE);

  await expect(page.getByText(/Java Backend Fresher/)).toBeVisible();
  await expect(page.getByRole("slider")).toHaveCount(3);
  await expect(
    page.getByRole("slider", { name: "Điểm kỹ năng Java" }),
  ).toBeVisible();
  await expect(
    page.getByRole("slider", { name: "Điểm kỹ năng Spring Boot" }),
  ).toBeVisible();
  await expect(
    page.getByRole("slider", { name: "Điểm kỹ năng SQL" }),
  ).toBeVisible();
  await expect(page.getByText("Khung đánh giá mặc định")).toHaveCount(0);
  await expect(page.getByText(/chưa có mục tiêu/i)).toHaveCount(0);
});

test("chấm thiếu 1 trên 5 kỹ năng thì báo lỗi đúng một lần và không gửi POST", async ({
  page,
}) => {
  const fixture = await selfAssessmentFixtures(page);
  await page.goto(PAGE);

  for (const skill of defaultSkills.slice(0, 4)) {
    await page
      .getByRole("slider", { name: `Điểm kỹ năng ${skill.name}` })
      .fill("70");
  }

  await page.getByRole("button", { name: "Gửi tự đánh giá" }).click();

  const scoreErrors = page.getByText("Vui lòng chấm điểm cho kỹ năng này", {
    exact: true,
  });
  await expect(scoreErrors).toHaveCount(1);
  await expect(scoreErrors).toBeVisible();
  expect(fixture.postBodies).toEqual([]);
});

test("ghi chú vượt quá 1000 ký tự bị chặn trước khi gửi POST", async ({
  page,
}) => {
  const fixture = await selfAssessmentFixtures(page);
  await page.goto(PAGE);

  await fillDefaultScores(page);
  await page
    .getByRole("textbox", {
      name: "Ghi chú kỹ năng Lập trình hướng đối tượng",
    })
    .fill("a".repeat(1001));

  await page.getByRole("button", { name: "Gửi tự đánh giá" }).click();

  await expect(
    page.getByText("Ghi chú tối đa 1000 ký tự", { exact: true }),
  ).toBeVisible();
  expect(fixture.postBodies).toEqual([]);
});

test("mẫu đang khoá hiện lock-notice có năm 2026 và ẩn toàn bộ form", async ({
  page,
}) => {
  await selfAssessmentFixtures(page, { template: "locked" });
  await page.goto(PAGE);

  const lockNotice = page.getByTestId("lock-notice");
  await expect(lockNotice).toBeVisible();
  await expect(lockNotice).toContainText(/2026/);
  await expect(page.getByRole("slider")).toHaveCount(0);
  await expect(
    page.getByRole("button", { name: "Gửi tự đánh giá" }),
  ).toHaveCount(0);
});

test("gửi thành công rồi tải lại trang trong 7 ngày thì thấy lock-notice và không có form", async ({
  page,
}) => {
  await selfAssessmentFixtures(page);
  await page.goto(PAGE);

  await fillDefaultScores(page);
  await page.getByRole("button", { name: "Gửi tự đánh giá" }).click();
  await expect(page.getByTestId("submit-success")).toBeVisible();

  await page.reload();

  const lockNotice = page.getByTestId("lock-notice");
  await expect(lockNotice).toBeVisible();
  await expect(lockNotice).toContainText(/16 tháng 12/);
  await expect(lockNotice).toContainText(/2026/);
  await expect(page.getByRole("slider")).toHaveCount(0);
  await expect(
    page.getByRole("button", { name: "Gửi tự đánh giá" }),
  ).toHaveCount(0);
});

test("POST trả 409 SELF_ASSESSMENT_TOO_SOON chuyển sang lock-notice theo errors.nextAllowedAt", async ({
  page,
}) => {
  await selfAssessmentFixtures(page, { submit: "tooSoon" });
  await page.goto(PAGE);

  await fillDefaultScores(page);
  await page.getByRole("button", { name: "Gửi tự đánh giá" }).click();

  const lockNotice = page.getByTestId("lock-notice");
  await expect(lockNotice).toBeVisible();
  await expect(lockNotice).toContainText(/16 tháng 12/);
  await expect(lockNotice).toContainText(/2026/);
  await expect(page.getByRole("slider")).toHaveCount(0);
  await expect(
    page.getByRole("button", { name: "Gửi tự đánh giá" }),
  ).toHaveCount(0);
});

test("khung trả 503 hiện cảnh báo lỗi kèm nút Thử lại và tải lại được sau khi phục hồi", async ({
  page,
}) => {
  const fixture = await selfAssessmentFixtures(page, {
    template: "unavailable",
  });
  await page.goto(PAGE);

  await expect(
    page
      .getByRole("alert")
      .filter({ hasText: "Dịch vụ tạm thời không khả dụng" }),
  ).toBeVisible();
  const retryButton = page.getByRole("button", { name: "Thử lại" });
  await expect(retryButton).toBeVisible();
  expect(fixture.templateCalls).toBe(1);

  fixture.recover();
  await retryButton.click();

  await expect(
    page.getByRole("heading", { name: "Khung đánh giá mặc định" }),
  ).toBeVisible();
  await expect(page.getByRole("slider")).toHaveCount(5);
  expect(fixture.templateCalls).toBe(2);
});

test("bấm Gửi hai lần liên tiếp rất nhanh khi POST chậm 300 ms chỉ gửi đúng 1 request", async ({
  page,
}) => {
  const fixture = await selfAssessmentFixtures(page, { submitDelayMs: 300 });
  await page.goto(PAGE);

  await fillDefaultScores(page);
  await page.getByRole("button", { name: "Gửi tự đánh giá" }).dblclick();

  await expect(page.getByTestId("submit-success")).toBeVisible();
  expect(fixture.postBodies).toHaveLength(1);
});
