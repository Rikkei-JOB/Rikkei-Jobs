import { test, expect, type Page } from "@playwright/test";
import { mkdir } from "node:fs/promises";
import path from "node:path";

const companyId = "40000000-0000-0000-0000-000000000003";
const jobId = "50000000-0000-0000-0000-000000000003";
const createdAt = "2026-11-25T02:00:00Z";
const updatedAt = "2026-11-25T02:00:00Z";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,DELETE,OPTIONS",
};

interface MockSkill {
  id: string;
  code: string;
  name: string;
  group?: string;
  active?: boolean;
}

const defaultCatalog: MockSkill[] = [
  { id: "s-java", code: "JAVA", name: "Java", group: "Backend", active: true },
  { id: "s-spring", code: "SPRING_BOOT", name: "Spring Boot", group: "Backend", active: true },
  { id: "s-sql", code: "SQL", name: "SQL", group: "Backend", active: true },
  { id: "s-react", code: "REACTJS", name: "ReactJS", group: "Frontend", active: true },
  { id: "s-js", code: "JAVASCRIPT", name: "JavaScript", group: "Frontend", active: true },
  { id: "s-git", code: "GIT", name: "Git", group: "DevOps", active: true },
  { id: "s-docker", code: "DOCKER", name: "Docker", group: "DevOps", active: true },
  { id: "s-old", code: "OLD", name: "Kỹ năng cũ", group: "Backend", active: false },
];

interface SetupOverrides {
  catalog?: MockSkill[];
  catalogFail?: boolean;
}

interface MockState {
  catalog: MockSkill[];
  // Cờ bật/tắt lỗi danh mục. Dùng cờ thay vì đếm lùi vì store auth hydrate muộn
  // (userId null → thật) khiến query danh mục bắn nhiều lần với nhiều lần thử lại,
  // nên số lần lỗi không cố định; test tự tắt cờ trước khi bấm "Thử lại".
  catalogFail: boolean;
  lastSkillIds: string | null;
}

/** Giả lập phiên HR, mock API tìm ứng viên và mở màn hình gợi ý ứng viên của JD. */
async function setup(page: Page, overrides: SetupOverrides = {}): Promise<MockState> {
  const hrUser = {
    id: "hr-user",
    fullName: "HR A",
    email: "hr@example.test",
    role: "HR" as const,
    companyId,
    mustChangePassword: false,
  };

  await page.addInitScript(
    (user) =>
      localStorage.setItem(
        "rikkei-jobs-auth",
        JSON.stringify({ state: { token: "test-token", user }, version: 0 }),
      ),
    hrUser,
  );

  const state: MockState = {
    catalog: overrides.catalog ? [...overrides.catalog] : [...defaultCatalog],
    catalogFail: overrides.catalogFail ?? false,
    lastSkillIds: null,
  };

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const method = request.method();

    if (method === "OPTIONS") {
      return route.fulfill({ status: 204, headers: cors });
    }

    const url = new URL(request.url());
    const pathname = url.pathname;
    const json = (data: unknown, status = 200) =>
      route.fulfill({ status, headers: cors, json: data });

    if (method === "GET" && pathname.endsWith("/auth/me")) {
      return json(hrUser);
    }

    if (method === "GET" && pathname.endsWith("/companies/me")) {
      return json({
        id: companyId,
        name: "Rikkei Solutions",
        taxCode: "0100000000",
        industry: null,
        size: null,
        address: null,
        city: null,
        website: null,
        logoUrl: null,
        description: null,
        status: "ACTIVE",
        createdAt,
        updatedAt,
      });
    }

    if (method === "GET" && pathname.endsWith("/skills")) {
      if (state.catalogFail) {
        return json({ code: "ERROR", message: "Lỗi" }, 500);
      }
      return json(state.catalog);
    }

    if (method === "GET" && pathname.endsWith(`/jobs/${jobId}`)) {
      return json({
        id: jobId,
        title: "Backend Developer Java",
        level: "JUNIOR",
        status: "APPROVED",
        deadline: "2027-01-03",
      });
    }

    if (method === "GET" && pathname.endsWith(`/jobs/${jobId}/candidates`)) {
      state.lastSkillIds = url.searchParams.get("skillIds");
      return json({
        items: [],
        total: 0,
        page: 1,
        size: 20,
        truncated: false,
        noSkills: false,
      });
    }

    if (method === "GET" && pathname.endsWith("/shortlist")) {
      return json({
        items: [],
        total: 0,
        page: 1,
        size: 20,
        truncated: false,
        noSkills: false,
      });
    }

    return json({});
  });

  await page.goto(`/hr/jobs/${jobId}/candidates`);
  await expect(page.getByRole("tab", { name: /^Gợi ý/ })).toBeVisible();

  return state;
}

test("groups skills into blocks and hides inactive skills", async ({ page }) => {
  await setup(page);

  const backend = page.getByRole("group", { name: /^Backend/ });
  const frontend = page.getByRole("group", { name: /^Frontend/ });
  const devops = page.getByRole("group", { name: /^DevOps/ });

  await expect(backend).toBeVisible();
  await expect(frontend).toBeVisible();
  await expect(devops).toBeVisible();

  await expect(backend.getByRole("button", { name: "Java", exact: true })).toBeVisible();
  await expect(backend.getByRole("button", { name: "Spring Boot", exact: true })).toBeVisible();
  await expect(backend.getByRole("button", { name: "SQL", exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Kỹ năng cũ", exact: true })).toHaveCount(0);
});

test("selecting chips sends skillIds in catalog order and updates the counters", async ({ page }) => {
  const state = await setup(page);

  const git = page.getByRole("button", { name: "Git", exact: true });
  const java = page.getByRole("button", { name: "Java", exact: true });

  await git.click();
  await java.click();

  await expect(git).toHaveAttribute("aria-pressed", "true");
  await expect(java).toHaveAttribute("aria-pressed", "true");
  await expect(page.getByText("Đã chọn 2")).toBeVisible();
  await expect(page.getByRole("group", { name: /^Backend/ })).toContainText("1/3");
  await expect.poll(() => state.lastSkillIds).toBe("s-java,s-git");
});

test("clears every selected skill", async ({ page }) => {
  const state = await setup(page);

  await page.getByRole("button", { name: "Java", exact: true }).click();
  await page.getByRole("button", { name: "Git", exact: true }).click();
  await expect.poll(() => state.lastSkillIds).toBe("s-java,s-git");

  const clearButton = page.getByRole("button", { name: "Bỏ chọn tất cả", exact: true });
  await clearButton.click();

  for (const name of ["Java", "Spring Boot", "SQL", "ReactJS", "JavaScript", "Git", "Docker"]) {
    await expect(page.getByRole("button", { name, exact: true })).toHaveAttribute(
      "aria-pressed",
      "false",
    );
  }
  await expect(page.getByText("Chưa chọn kỹ năng nào")).toBeVisible();
  await expect(clearButton).toBeHidden();
  // Không kiểm tra lastSkillIds ở đây: truy vấn ứng viên cho skillIds rỗng đã được cache lúc tải
  // trang (staleTime 30s) nên bỏ chọn hết phục vụ lại từ cache, không bắn request mới. Trạng thái
  // UI phía trên đã chứng minh bộ lọc được xoá sạch.
});

test("toggles a chip with Space and Enter", async ({ page }) => {
  await setup(page);

  const sql = page.getByRole("button", { name: "SQL", exact: true });
  await sql.focus();

  await page.keyboard.press("Space");
  await expect(sql).toHaveAttribute("aria-pressed", "true");

  await page.keyboard.press("Enter");
  await expect(sql).toHaveAttribute("aria-pressed", "false");
});

test("uses buttons instead of checkboxes or a native select", async ({ page }) => {
  await setup(page);

  await expect(page.getByRole("button", { name: "Java", exact: true })).toBeVisible();
  await expect(page.getByRole("checkbox")).toHaveCount(0);
  await expect(page.locator("select#skill-filter")).toHaveCount(0);
});

test("shows an error with a retry when the catalog fails", async ({ page }) => {
  const state = await setup(page, { catalogFail: true });

  const alert = page.getByRole("alert").filter({ hasText: "Không tải được danh mục kỹ năng." });
  await expect(alert).toBeVisible();

  // Tắt lỗi rồi bấm "Thử lại" để refetch thành công.
  state.catalogFail = false;
  await page.getByRole("button", { name: "Thử lại", exact: true }).click();
  await expect(page.getByRole("button", { name: "Java", exact: true })).toBeVisible();
});

test("shows a message when the catalog is empty", async ({ page }) => {
  await setup(page, { catalog: [] });

  await expect(page.getByText("Chưa có kỹ năng trong danh mục.")).toBeVisible();
});

test("puts skills without a group into the Khác block", async ({ page }) => {
  await setup(page, {
    catalog: [{ id: "s-x", code: "X", name: "Không nhóm" }],
  });

  const otherBlock = page.getByRole("group", { name: /^Khác/ });
  await expect(otherBlock).toBeVisible();

  const chip = otherBlock.getByRole("button", { name: "Không nhóm", exact: true });
  await expect(chip).toBeVisible();
  await chip.click();
  await expect(chip).toHaveAttribute("aria-pressed", "true");
});

test("fits a 360px viewport with a large catalog", async ({ page }) => {
  const largeCatalog: MockSkill[] = Array.from({ length: 45 }, (_, index) => {
    const n = index + 1;
    return {
      id: `s-${n}`,
      code: `SKILL_${n}`,
      name: `Kỹ năng ${n}`,
      group: `G${(index % 7) + 1}`,
      active: true,
    };
  });

  await page.setViewportSize({ width: 360, height: 640 });
  await setup(page, { catalog: largeCatalog });

  await expect(page.getByRole("group", { name: /^G1/ })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});

for (const viewport of [
  { name: "desktop", width: 1440, height: 1000 },
  { name: "mobile", width: 390, height: 844 },
]) {
  test(`chụp ảnh khối kỹ năng ${viewport.name}`, async ({ page }) => {
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    await setup(page);

    await page.waitForLoadState("networkidle");
    await page.evaluate(() => document.fonts.ready);
    await page.addStyleTag({ content: "nextjs-portal { display: none !important; }" });

    const tag = process.env.SHOT_TAG ?? "sau";
    const screenshotPath = path.resolve(
      "../docs/api/screenshots/UI-01/" + tag + "-sourcing-skills-" + viewport.name + ".png",
    );
    await mkdir(path.dirname(screenshotPath), { recursive: true });
    await page.screenshot({ path: screenshotPath, animations: "disabled" });
  });
}
