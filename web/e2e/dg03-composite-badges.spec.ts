import path from "node:path";
import { test, expect, type Page } from "@playwright/test";
import { signIn, userId } from "./ut01-fixtures";

// Ảnh màn hình cho PR chỉ được chụp khi đặt DG03_SCREENSHOTS=1; mặc định các ca chỉ kiểm tra hành vi.
const SHOT = process.env.DG03_SCREENSHOTS === "1";
const SHOT_DIR = path.resolve(process.cwd(), "..", "docs", "screenshots", "DG-03");

async function shot(page: Page, name: string, fullPage = true) {
  if (!SHOT) return;
  await page.screenshot({ path: path.join(SHOT_DIR, name), fullPage });
}

const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,PUT,OPTIONS" };

const javaSkill = {
  skill: { id: "sk-java", code: "JAVA", name: "Java", group: "Backend", active: true },
  verifiedScore: 86, selfScore: null, level: "EXCELLENT", evidences: [],
  sources: [
    { source: "LMS", score: 65, weight: 30, share: 19.5 },
    { source: "EXAM", score: 100, weight: 20, share: 20 },
    { source: "MENTOR", score: 100, weight: 25, share: 25 },
  ],
  manual: null,
};
const composite = { score: 46.666667, level: "FAIR", targetName: "Java Backend", reason: null, unavailable: false };
const badge = {
  badgeId: "b-1", code: "JAVA_PROFICIENT", name: "Java Thành thạo", icon: "award",
  condition: "Điểm xác thực Java từ 80 trở lên", grantedAt: "2026-11-20T03:00:00Z", revokedAt: null,
};

type Mock = { skills?: unknown; composite?: unknown; badges?: unknown; compositeStatus?: number; badgesStatus?: number };

/** Dựng mock cho trang hồ sơ của chính ứng viên; đường chưa khai báo trả `[]` như điều kiện thật của e2e. */
async function mockProfile(page: Page, mock: Mock = {}) {
  await signIn(page);
  const calls = { composite: 0, badges: 0 };
  await page.route("**/api/v1/**", async route => {
    const request = route.request();
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const p = new URL(request.url()).pathname;
    if (p.endsWith("/auth/me")) return route.fulfill({ headers: cors, json: {
      id: userId, fullName: "Nguyễn Văn An", email: "candidate@example.test", role: "CANDIDATE", companyId: null, mustChangePassword: false,
    } });
    if (p.endsWith("/profiles/me/skills") && mock.skills !== undefined) return route.fulfill({ headers: cors, json: mock.skills });
    if (p.endsWith("/profiles/me/composite")) {
      calls.composite++;
      if (mock.compositeStatus) return route.fulfill({ status: mock.compositeStatus, headers: cors, json: { code: "NOT_FOUND", message: "Không tìm thấy" } });
      if (mock.composite !== undefined) return route.fulfill({ headers: cors, json: mock.composite });
    }
    if (p.endsWith("/profiles/me/badges")) {
      calls.badges++;
      if (mock.badgesStatus) return route.fulfill({ status: mock.badgesStatus, headers: cors, json: { code: "NOT_FOUND", message: "Không tìm thấy" } });
      if (mock.badges !== undefined) return route.fulfill({ headers: cors, json: mock.badges });
    }
    return route.fulfill({ headers: cors, json: [] });
  });
  return calls;
}

const compositeBlock = (page: Page) => page.getByRole("region", { name: "Chỉ số năng lực chung" });
const badgeBlock = (page: Page) => page.getByRole("region", { name: "Huy hiệu đã xác thực" });

test("hiện chỉ số chung, huy hiệu và hộp thoại điều kiện đạt", async ({ page }) => {
  await mockProfile(page, { skills: [javaSkill], composite, badges: [badge] });
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto("/candidate/profile");
  const block = compositeBlock(page);
  await expect(block).toContainText("46.7");
  await expect(block.getByText("Khá", { exact: true })).toBeVisible();
  await expect(block).toContainText("Vị trí mục tiêu: Java Backend");
  await expect(page.getByTestId("skill-row")).toHaveCount(1);
  await shot(page, "profile-desktop.png");

  await badgeBlock(page).getByRole("button", { name: "Java Thành thạo" }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog).toContainText("Điều kiện đạt");
  await expect(dialog).toContainText("Điểm xác thực Java từ 80 trở lên");
  await expect(dialog).toContainText("Đạt từ");
  await expect(dialog).toContainText("20/11/2026");
  await shot(page, "badge-dialog.png", false);
  await page.keyboard.press("Escape");
  await expect(dialog).toBeHidden();
});

test("nút Nguồn điểm mở popover liệt kê các nguồn và mở được bằng bàn phím", async ({ page }) => {
  await mockProfile(page, { skills: [javaSkill], composite, badges: [] });
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto("/candidate/profile");
  const trigger = page.getByRole("button", { name: /^Nguồn điểm/ });
  await trigger.click();
  const popup = page.getByRole("dialog").filter({ hasText: "Điểm Java gồm" });
  await expect(popup).toContainText("LMS");
  await expect(popup).toContainText("Khảo thí");
  await expect(popup).toContainText("Mentor");
  await expect(popup).toContainText("trọng số 30%");
  await expect(popup).toContainText("trọng số 20%");
  await expect(popup).toContainText("trọng số 25%");
  await shot(page, "source-popover.png", false);
  await page.keyboard.press("Escape");
  await expect(popup).toBeHidden();

  await trigger.focus();
  await page.keyboard.press("Enter");
  await expect(popup).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(popup).toBeHidden();
});

test("điểm chỉnh tay hiện nhãn Đã điều chỉnh và lý do trong popover", async ({ page }) => {
  const adjusted = { ...javaSkill, manual: { score: 60, reason: "Hiệu chỉnh sau phỏng vấn", createdAt: "2026-12-01T02:00:00Z" } };
  await mockProfile(page, { skills: [adjusted], composite, badges: [] });
  await page.goto("/candidate/profile");
  await expect(page.getByTestId("skill-row").getByText("Đã điều chỉnh", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: /^Nguồn điểm/ }).click();
  await expect(page.getByRole("dialog").filter({ hasText: "Điểm Java gồm" })).toContainText("Hiệu chỉnh sau phỏng vấn");
});

test("các trạng thái đặc biệt của khối chỉ số chung", async ({ page }) => {
  // NO_TARGET: lời mời kèm liên kết chọn vị trí mục tiêu.
  await mockProfile(page, {
    skills: [javaSkill], badges: [],
    composite: { score: null, level: null, targetName: null, reason: "NO_TARGET", unavailable: false },
  });
  await page.goto("/candidate/profile");
  const link = compositeBlock(page).getByRole("link", { name: /Chọn vị trí/ });
  await expect(link).toHaveAttribute("href", "/candidate/gap-analysis");
});

test("JOB_TARGET nói rõ mục tiêu là tin tuyển dụng", async ({ page }) => {
  await mockProfile(page, {
    skills: [javaSkill], badges: [],
    composite: { score: null, level: null, targetName: null, reason: "JOB_TARGET", unavailable: false },
  });
  await page.goto("/candidate/profile");
  await expect(compositeBlock(page)).toContainText("tin tuyển dụng");
});

test("unavailable hiện nút Thử lại, bấm gọi lại /composite và kỹ năng vẫn hiện", async ({ page }) => {
  const calls = await mockProfile(page, {
    skills: [javaSkill], badges: [],
    composite: { score: null, level: null, targetName: null, reason: null, unavailable: true },
  });
  await page.goto("/candidate/profile");
  const retry = compositeBlock(page).getByRole("button", { name: "Thử lại" });
  await expect(retry).toBeVisible();
  const before = calls.composite;
  expect(before).toBeGreaterThan(0);
  await retry.click();
  await expect.poll(() => calls.composite).toBeGreaterThan(before);
  await expect(page.getByTestId("skill-row")).toHaveCount(1);
});

test("mặc định [] cho /composite và /badges: kỹ năng vẫn hiện, không lỗi, huy hiệu rỗng", async ({ page }) => {
  const errors: Error[] = [];
  page.on("pageerror", e => errors.push(e));
  await mockProfile(page, { skills: [javaSkill] });
  await page.goto("/candidate/profile");
  await expect(page.getByTestId("skill-row")).toHaveCount(1);
  await expect(badgeBlock(page)).toContainText("Chưa có huy hiệu nào");
  await expect(compositeBlock(page)).toHaveCount(0);
  expect(errors).toEqual([]);
});

test("/composite và /badges trả 404: khối ẩn, kỹ năng vẫn hiện, không Alert đỏ", async ({ page }) => {
  await mockProfile(page, { skills: [javaSkill], compositeStatus: 404, badgesStatus: 404 });
  await page.goto("/candidate/profile");
  await expect(page.getByTestId("skill-row")).toHaveCount(1);
  await expect(compositeBlock(page)).toHaveCount(0);
  await expect(badgeBlock(page)).toHaveCount(0);
  // Bỏ qua vùng thông báo tuyến rỗng của Next.js; chỉ đếm Alert có nội dung.
  await expect(page.getByRole("alert").filter({ hasText: /\S/ })).toHaveCount(0);
});

test("trang công khai hiện huy hiệu và không gọi /badges; thiếu badges hiện trạng thái rỗng", async ({ page }) => {
  const publicProfile = {
    visible: true, fullName: "Nguyễn Văn An", headline: "Backend Developer", program: "Kỹ sư phần mềm", courseName: "K25",
    skills: [{ name: "Java", group: "Backend", level: "EXCELLENT", verifiedScore: 86 }],
    internships: [], iocInternships: [],
  };
  let withBadges = true;
  const badgeRequests: string[] = [];
  page.on("request", r => { if (r.url().includes("/badges")) badgeRequests.push(r.url()); });
  await page.route("**/api/v1/**", async route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    if (new URL(route.request().url()).pathname.endsWith("/profile/public/tok-1")) {
      return route.fulfill({ headers: cors, json: withBadges ? {
        ...publicProfile,
        badges: [{ code: "JAVA_PROFICIENT", name: "Java Thành thạo", icon: "award", condition: "Điểm xác thực Java từ 80 trở lên", grantedAt: "2026-11-20T03:00:00Z" }],
      } : publicProfile });
    }
    return route.fulfill({ headers: cors, json: [] });
  });

  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto("/p/tok-1");
  await expect(page.getByRole("button", { name: "Java Thành thạo" })).toBeVisible();
  await shot(page, "public-badges.png");
  expect(badgeRequests).toEqual([]);

  withBadges = false;
  await page.reload();
  await expect(page.getByText("Chưa có huy hiệu nào.", { exact: true })).toBeVisible();
  expect(badgeRequests).toEqual([]);
});

test("khung nhìn 375px: khối chỉ số và dải huy hiệu không tràn ngang", async ({ page }) => {
  await mockProfile(page, {
    skills: [javaSkill], composite,
    badges: [badge, { ...badge, badgeId: "b-2", code: "JAVA_EXPERT_VERY_LONG", name: "Chuyên gia Java Backend cấp độ rất cao đã xác thực" }],
  });
  await page.setViewportSize({ width: 375, height: 800 });
  await page.goto("/candidate/profile");
  await expect(compositeBlock(page)).toContainText("46.7");
  await expect(badgeBlock(page).getByRole("button")).toHaveCount(2);
  const overflow = await page.evaluate(() => ({ scroll: document.body.scrollWidth, client: document.body.clientWidth }));
  expect(overflow.scroll).toBeLessThanOrEqual(overflow.client);
  await shot(page, "profile-mobile.png");
});
