import { test, expect } from "@playwright/test";
import { boardFixtures, cors, fixtureJobs, fixtureSkills } from "./candidate-career-fixtures";
import { chooseOption, expectOption } from "./select-menu";

test("combined filters survive a reload", async ({ page }) => {
  const fixture = await boardFixtures(page);
  const [javaSkill] = fixtureSkills;
  const [javaJob] = fixtureJobs;

  await page.goto("/candidate/jobs");
  const cards = page.locator(".jb-list").getByRole("article");
  await expect(cards).toHaveCount(fixtureJobs.length);

  // Lọc theo ô Vị trí trên thanh tìm kiếm.
  const positionBox = page.getByRole("searchbox", { name: "Vị trí" });
  await positionBox.fill("Backend");
  await page.getByRole("button", { name: "Tìm kiếm", exact: true }).click();
  await expect(page).toHaveURL(/[?&]position=Backend/);

  // Chọn thêm kỹ năng Java trong Popover chọn nhiều kỹ năng.
  const skillButton = page.getByRole("button", { name: "Kỹ năng" });
  await skillButton.click();
  const javaCheckbox = page.getByRole("checkbox", { name: "Java" });
  await javaCheckbox.click();
  await expect(javaCheckbox).toBeChecked();
  await page.keyboard.press("Escape");
  await expect(page).toHaveURL(new RegExp(`[?&]skills=${javaSkill.id}`));
  await expect(skillButton).toHaveText("Kỹ năng (1)");

  // Kết hợp thêm bộ lọc cấp bậc của JD Java.
  await chooseOption(page.getByLabel("Cấp bậc"), javaJob.level!);
  await expect(page).toHaveURL(new RegExp(`[?&]level=${javaJob.level}`));

  await expect(cards).toHaveCount(1);
  await expect(cards.first()).toContainText("Java Backend Developer");

  await expect.poll(() => {
    const last = fixture.listRequests.at(-1);
    return last
      ? {
          position: last.searchParams.get("position"),
          skillIds: last.searchParams.get("skillIds"),
          level: last.searchParams.get("level"),
        }
      : null;
  }).toEqual({
    position: "Backend",
    skillIds: javaSkill.id,
    level: javaJob.level,
  });

  // Tải lại trang: URL, giá trị các ô lọc và danh sách kết quả vẫn giữ nguyên.
  await page.reload();
  await expect(page).toHaveURL(/[?&]position=Backend/);
  await expect(page).toHaveURL(new RegExp(`[?&]skills=${javaSkill.id}`));
  await expect(page).toHaveURL(new RegExp(`[?&]level=${javaJob.level}`));
  await expect(positionBox).toHaveValue("Backend");
  await expect(skillButton).toHaveText("Kỹ năng (1)");
  await expectOption(page.getByLabel("Cấp bậc"), javaJob.level!);
  await expect(cards).toHaveCount(1);
  await expect(cards.first()).toContainText("Java Backend Developer");

  // Tìm thêm từ khoá không làm mất bộ lọc kỹ năng và cấp bậc đang bật.
  await page.getByRole("searchbox", { name: "Từ khoá" }).fill("Java");
  await page.getByRole("button", { name: "Tìm kiếm", exact: true }).click();
  await expect(page).toHaveURL(/[?&]q=Java/);

  const paramsAfterSearch = new URL(page.url()).searchParams;
  expect(paramsAfterSearch.get("q")).toBe("Java");
  expect(paramsAfterSearch.get("position")).toBe("Backend");
  expect(paramsAfterSearch.get("skills")).toBe(javaSkill.id);
  expect(paramsAfterSearch.get("level")).toBe(javaJob.level);
});

test("unknown skill id in the URL is ignored", async ({ page }) => {
  const fixture = await boardFixtures(page);
  const unknownSkillId = "00000000-0000-0000-0000-00000000dead";

  await page.goto(`/candidate/jobs?skills=${unknownSkillId}`);
  const cards = page.locator(".jb-list").getByRole("article");
  await expect(cards).toHaveCount(fixtureJobs.length);
  await expect(page.getByRole("button", { name: "Kỹ năng" })).toHaveText("Kỹ năng");

  expect(fixture.listRequests.length).toBeGreaterThan(0);
  for (const requestUrl of fixture.listRequests) {
    expect(requestUrl.searchParams.get("skillIds")).toBeNull();
  }
});

test("candidate can sort by best match", async ({ page }) => {
  const fixture = await boardFixtures(page);
  const [javaJob, platformJob, reactJob] = fixtureJobs;

  await page.goto("/candidate/jobs");
  const cards = page.locator(".jb-list").getByRole("article");
  await expect(cards).toHaveCount(3);

  // Mặc định sắp theo Mới nhất: Java (62% mid), Platform (34% low), React (86% high).
  await expect(cards.nth(0)).toContainText(javaJob.title);
  await expect(cards.nth(0).locator(".jb-match")).toHaveText("62% khớp");
  await expect(cards.nth(0).locator(".jb-match")).toHaveClass(/\bjb-match-mid\b/);

  await expect(cards.nth(1)).toContainText(platformJob.title);
  await expect(cards.nth(1).locator(".jb-match")).toHaveText("34% khớp");
  await expect(cards.nth(1).locator(".jb-match")).toHaveClass(/\bjb-match-low\b/);

  await expect(cards.nth(2)).toContainText(reactJob.title);
  await expect(cards.nth(2).locator(".jb-match")).toHaveText("86% khớp");
  await expect(cards.nth(2).locator(".jb-match")).toHaveClass(/\bjb-match-high\b/);

  // Chuyển sang sắp theo Phù hợp nhất: thứ tự giảm dần theo điểm khớp (86 → 62 → 34).
  const sortTrigger = page.getByLabel("Sắp xếp");
  await chooseOption(sortTrigger, "match");
  await expect(page).toHaveURL(/[?&]sort=match/);
  await expect(cards.nth(0)).toContainText(reactJob.title);
  await expect(cards.nth(1)).toContainText(javaJob.title);
  await expect(cards.nth(2)).toContainText(platformJob.title);
  expect(fixture.listRequests.at(-1)?.searchParams.get("sort")).toBe("match");

  // Đổi về Mới nhất thì xoá tham số sort khỏi URL.
  await chooseOption(sortTrigger, "newest");
  await expect(page).toHaveURL(/\/candidate\/jobs$/);
  expect(new URL(page.url()).searchParams.has("sort")).toBe(false);
  await expect(cards.nth(0)).toContainText(javaJob.title);
});

test("guest never sees the match option or scores", async ({ page }) => {
  const fixture = await boardFixtures(page, { signedIn: false });

  await page.goto("/jobs?sort=match");
  const cards = page.locator(".jb-list").getByRole("article");
  await expect(cards).toHaveCount(fixtureJobs.length);

  const sortTrigger = page.getByLabel("Sắp xếp");
  await expectOption(sortTrigger, "newest");

  await sortTrigger.click();
  await expect(page.getByRole("option", { name: "Mới nhất" })).toBeVisible();
  await expect(page.getByRole("option", { name: "Phù hợp nhất" })).toHaveCount(0);
  await page.keyboard.press("Escape");

  await expect(cards.filter({ hasText: "% khớp" })).toHaveCount(0);
  expect(fixture.listRequests.length).toBeGreaterThan(0);
  for (const requestUrl of fixture.listRequests) {
    expect(requestUrl.searchParams.get("sort")).not.toBe("match");
  }
});

test("match sort unavailable offers a way back to newest", async ({ page }) => {
  await boardFixtures(page, { failMatch: true });

  await page.goto("/candidate/jobs?sort=match");
  const alert = page
    .getByRole("alert")
    .filter({ hasText: "Không lấy được điểm kỹ năng của ứng viên, vui lòng thử lại." });
  await expect(alert).toBeVisible();

  const fallbackButton = alert.getByRole("button", { name: "Sắp theo Mới nhất", exact: true });
  await expect(fallbackButton).toBeVisible();
  await fallbackButton.click();

  await expect(page).toHaveURL(/\/candidate\/jobs$/);
  expect(new URL(page.url()).searchParams.has("sort")).toBe(false);
  await expect(page.locator(".jb-list").getByRole("article")).toHaveCount(fixtureJobs.length);
});

test("empty result lists removable filter chips", async ({ page }) => {
  await boardFixtures(page);

  await page.goto("/candidate/jobs?q=zzzzz&city=H%C3%A0%20N%E1%BB%99i");
  await expect(page.getByRole("heading", { name: "Không tìm thấy việc làm phù hợp" })).toBeVisible();

  const chipList = page.getByRole("list", { name: "Bộ lọc đang bật" });
  await expect(chipList).toBeVisible();
  const chips = chipList.getByRole("listitem");
  await expect(chips).toHaveCount(2);
  await expect(chips.nth(0)).toContainText("Từ khoá: “zzzzz”");
  await expect(chips.nth(1)).toContainText("Thành phố: Hà Nội");

  // Bỏ chip từ khoá: còn lọc Thành phố Hà Nội nên hiện đúng JD Java.
  await page.getByRole("button", { name: "Bỏ lọc: Từ khoá: “zzzzz”", exact: true }).click();
  const cards = page.locator(".jb-list").getByRole("article");
  await expect(cards).toHaveCount(1);
  await expect(cards.first()).toContainText("Java Backend Developer");
  await expectOption(page.getByLabel("Thành phố"), "Hà Nội");

  // Xoá nốt bộ lọc còn lại để về danh sách đầy đủ và URL sạch.
  await page.getByRole("button", { name: "Xoá bộ lọc", exact: true }).click();
  await expect(cards).toHaveCount(fixtureJobs.length);
  await expect(page).toHaveURL(/\/candidate\/jobs$/);
});

test("board is not squeezed by the candidate shell", async ({ page }) => {
  await boardFixtures(page);

  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/candidate/jobs");
  const cards = page.locator(".jb-list").getByRole("article");
  await expect(cards).toHaveCount(fixtureJobs.length);

  const hero = page.locator(".jb-hero");
  await expect(hero).toBeVisible();
  const desktopBox = await hero.boundingBox();
  expect(desktopBox).not.toBeNull();
  expect(desktopBox!.width).toBeGreaterThanOrEqual(1430);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);

  await page.setViewportSize({ width: 360, height: 800 });
  await expect(hero).toBeVisible();
  const mobileBox = await hero.boundingBox();
  expect(mobileBox).not.toBeNull();
  expect(mobileBox!.width).toBeGreaterThanOrEqual(350);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
});

test("candidate menu links to the candidate board", async ({ page, context }) => {
  await boardFixtures(page);
  await page.route("**/api/v1/public/companies", route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    return route.fulfill({ headers: cors, json: [] });
  });

  await page.goto("/");
  const candidateNav = page.getByRole("navigation", { name: "Menu ứng viên" });
  await expect(candidateNav.getByRole("link", { name: "Việc làm IT", exact: true })).toHaveAttribute(
    "href",
    "/candidate/jobs",
  );

  // Mở trang mới chưa đăng nhập để kiểm tra liên kết khách trỏ về /jobs.
  const guestPage = await context.newPage();
  try {
    await boardFixtures(guestPage, { signedIn: false });
    await guestPage.route("**/api/v1/public/companies", route => {
      if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
      return route.fulfill({ headers: cors, json: [] });
    });

    await guestPage.goto("/");
    await expect(guestPage.getByRole("navigation", { name: "Menu ứng viên" })).toHaveCount(0);
    const guestNav = guestPage.getByRole("navigation", { name: "Điều hướng chính", exact: true });
    await expect(guestNav.getByRole("link", { name: "Việc làm IT", exact: true })).toHaveAttribute("href", "/jobs");
  } finally {
    await guestPage.close();
  }
});

test("quick preview and prefetch never track a view", async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 720 });
  const fixture = await boardFixtures(page);

  await page.goto("/candidate/jobs");
  const cards = page.locator(".jb-list").getByRole("article");
  await expect(cards).toHaveCount(fixtureJobs.length);

  // Chờ khung xem nhanh tải xong tin đầu tiên trước khi thao tác sang thẻ thứ hai.
  const preview = page.getByRole("complementary", { name: "Xem nhanh việc làm" });
  await expect(preview.getByRole("heading", { level: 2, name: fixtureJobs[0].title })).toBeVisible();

  const secondJob = fixtureJobs[1];
  const secondTitleLink = cards.nth(1).getByRole("link", { name: secondJob.title });
  await secondTitleLink.hover();
  await secondTitleLink.click();

  await expect(page).toHaveURL(`/candidate/jobs?job=${secondJob.id}`);
  await expect(preview.getByRole("heading", { level: 2, name: secondJob.title })).toBeVisible();

  // Từ M3 backend ghi lượt xem khi track=true (mặc định), nên bảng việc làm luôn gửi track=false.
  expect(fixture.detailRequests.length).toBeGreaterThan(0);
  for (const detailUrl of fixture.detailRequests) {
    expect(detailUrl.searchParams.get("track")).toBe("false");
  }
});
