import { test, expect, type Page } from "@playwright/test";
import { signIn, userId } from "./ut01-fixtures";
const id = "71000000-0000-0000-0000-000000000001";
const card = {
  id,
  batchId: "IOC-JB-2026-09",
  batchName: "IOC Java Backend 09/2026",
  groupName: "Nhóm 2",
  topicName: "Hệ thống đặt lịch phòng họp",
  mentorEmail: "mentor@test.local",
  mentorName: "Nguyễn Minh",
  startDate: "2026-09-07",
  endDate: "2026-10-30",
  finalScore: null,
  acceptedTaskCount: 3,
  syncedAt: "2026-12-12T01:00:00Z",
};
const detail = {
  ...card,
  status: "IN_PROGRESS",
  summary: { acceptedTaskCount: 3, provisionalScore: 8.5 },
  weeklyAcceptedTasks: [
    { weekStart: "2026-09-07", acceptedTaskCount: 0 },
    { weekStart: "2026-09-14", acceptedTaskCount: 3 },
  ],
  tasks: {
    items: [
      {
        id: "t1",
        title: "API đặt phòng",
        acceptedScore: 0,
        acceptedAt: "2026-09-15T01:00:00Z",
      },
    ],
    total: 21,
    page: 1,
    size: 20,
  },
  mentorFeedback: {
    status: "AVAILABLE",
    items: [
      {
        mentorName: "Nguyễn Minh",
        overallComment: "Hoàn thành tốt API",
        submittedAt: "2026-10-30T01:00:00Z",
      },
    ],
  },
};
async function setup(
  page: Page,
  kind: "profile" | "public" | "company",
  feedback = "AVAILABLE",
  progress = "AVAILABLE",
  hasAcceptedTasks = true,
) {
  if (kind === "profile") await signIn(page);
  const user = {
    id: userId,
    fullName: "Nguyễn Văn An",
    email: "candidate@test.local",
    role: kind === "company" ? "HR" : "CANDIDATE",
    companyId: kind === "company" ? "company-a" : null,
    mustChangePassword: false,
  };
  if (kind === "company")
    await page.addInitScript(
      (u) =>
        localStorage.setItem(
          "rikkei-jobs-auth",
          JSON.stringify({ state: { token: "test", user: u }, version: 0 }),
        ),
      user,
    );
  let forbidden = false;
  await page.route("**/api/v1/**", (route) => {
    const url = new URL(route.request().url()),
      path = url.pathname;
    const headers = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Headers": "Authorization,Content-Type",
    };
    if (route.request().method() === "OPTIONS")
      return route.fulfill({ status: 204, headers });
    let json: unknown = [];
    if (path.endsWith("/auth/me")) json = user;
    else if (path.endsWith("/profiles/me"))
      json = {
        userId,
        fullName: user.fullName,
        email: user.email,
        program: "IT",
        classCode: "K1",
        courseName: "K25",
        visibility: "PRIVATE",
      };
    else if (path.endsWith("/profile/public/demo"))
      json = {
        visible: true,
        fullName: user.fullName,
        skills: [],
        internships: [],
        iocInternships: [card],
      };
    else if (path.endsWith("/internships")) json = [card];
    else if (
      path.includes("/internships/" + id) ||
      path.endsWith("/companies/me/interns/" + userId)
    ) {
      if (forbidden)
        return route.fulfill({
          status: 404,
          headers,
          json: {
            code: "NOT_FOUND",
            message: "Không tìm thấy thông tin thực tập",
          },
        });
      const pageNumber = Number(url.searchParams.get("page") || 1);
      const current = {
        ...detail,
        summary: hasAcceptedTasks ? detail.summary : { acceptedTaskCount: 0, provisionalScore: null },
        weeklyAcceptedTasks: hasAcceptedTasks ? detail.weeklyAcceptedTasks : detail.weeklyAcceptedTasks.map((week) => ({
          ...week,
          acceptedTaskCount: 0,
        })),
        tasks: hasAcceptedTasks ? {
          ...detail.tasks,
          page: pageNumber,
          items:
            pageNumber === 1
              ? detail.tasks.items
              : [
                  {
                    id: "t2",
                    title: "Báo cáo tuần cuối",
                    acceptedScore: null,
                    acceptedAt: "2026-09-16T01:00:00Z",
                  },
                ],
        } : { items: [], total: 0, page: 1, size: 20 },
        mentorFeedback: {
          ...detail.mentorFeedback,
          status: feedback,
          items: feedback === "AVAILABLE" ? detail.mentorFeedback.items : [],
        },
      };
      json =
        kind === "company"
          ? {
              fullName: user.fullName,
              jobTitle: "Thực tập Java",
              batchId: card.batchId,
              progressStatus: progress,
              progress: progress === "AVAILABLE" ? current : null,
            }
          : current;
    }
    return route.fulfill({ headers, json });
  });
  return () => {
    forbidden = true;
  };
}
for (const kind of ["profile", "public"] as const) {
  test(
    kind + " shows verified card opens accepted tasks and pages safely",
    async ({ page }) => {
      await setup(page, kind);
      await page.goto(kind === "profile" ? "/candidate/profile" : "/p/demo");
      const region = page.getByRole("region", { name: "Thực tập IOC" });
      await expect(region.getByText("Đã xác thực từ lms-pm")).toBeVisible();
      await expect(
        region.getByText("Đang thực tập", { exact: true }),
      ).toBeVisible();
      await region
        .getByRole("button", { name: "Xem task đã nghiệm thu" })
        .click();
      const dialog = page.getByRole("dialog");
      await expect(
        dialog.getByText("API đặt phòng", { exact: true }),
      ).toBeVisible();
      await expect(dialog.getByText("Hoàn thành tốt API")).toBeVisible();
      await dialog.getByRole("button", { name: "Trang sau" }).click();
      await expect(dialog.getByText("Báo cáo tuần cuối")).toBeVisible();
      await expect(
        dialog.getByText("Chưa có điểm", { exact: true }),
      ).toBeVisible();
      await page.keyboard.press("Escape");
      await expect(dialog).toHaveCount(0);
    },
  );
}
test("HR sees weekly chart including zero and submitted mentor feedback", async ({
  page,
}) => {
  await setup(page, "company");
  await page.goto("/hr/interns/" + userId);
  await expect(page.getByRole("heading", { name: "Nguyễn Văn An", level: 1 })).toBeVisible();
  await expect(page.getByText("Mentor · Nguyễn Minh", { exact: true })).toBeVisible();
  await expect(page.getByText("Chưa có điểm", { exact: true })).toBeVisible();
  await expect(page.getByText("API đặt phòng", { exact: true })).toBeVisible();
  const chart = page.getByRole("img", { name: "Task nghiệm thu theo tuần" });
  await expect(chart.getByText("Sprint 1", { exact: true })).toBeVisible();
  await expect(chart.getByText("Sprint 2", { exact: true })).toBeVisible();
  await expect(chart).toHaveAttribute("height", "144");
  await expect(chart.locator("rect")).toHaveCount(2);
  await expect(chart.locator("rect").last()).toHaveAttribute("width", "36");
  const offsetFromCenter = await chart.evaluate((svg) => {
    const chartBounds = svg.getBoundingClientRect();
    const containerBounds = svg.parentElement!.getBoundingClientRect();
    return Math.abs(chartBounds.left + chartBounds.width / 2 - containerBounds.left - containerBounds.width / 2);
  });
  expect(offsetFromCenter).toBeLessThan(1);
  await page.getByText("Xem số liệu theo tuần", { exact: true }).click();
  await expect(page.getByRole("row", { name: /Sprint 1/ })).toContainText("07/09/2026");
  await expect(
    page.getByRole("cell", { name: "0", exact: true }),
  ).toBeVisible();
  await expect(page.getByText("Đang thực tập", { exact: true })).toBeVisible();
  await page.setViewportSize({ width: 360, height: 900 });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
});
test("HR thấy thông báo và bảng chi tiết khi mọi sprint đều có 0 task", async ({ page }) => {
  await setup(page, "company", "AVAILABLE", "AVAILABLE", false);
  await page.goto("/hr/interns/" + userId);
  const section = page.getByRole("region", { name: "Thống kê task nghiệm thu theo tuần" });
  await expect(section.getByText("Chưa có task được nghiệm thu trong các sprint này.")).toBeVisible();
  await expect(section.getByRole("img")).toHaveCount(0);
  const table = section.getByRole("table");
  await expect(table.getByRole("row", { name: /Sprint 1/ })).toContainText("07/09/2026");
  await expect(table.getByRole("cell", { name: "0", exact: true })).toHaveCount(2);
});
for (const status of ["UNLINKED", "UNAVAILABLE"])
  test("mentor " + status + " stays distinct from empty", async ({ page }) => {
    await setup(page, "company", status);
    await page.goto("/hr/interns/" + userId);
    await expect(
      page.getByText(
        status === "UNLINKED"
          ? "Chưa liên kết nhận xét cho đợt này"
          : "Nhận xét mentor tạm thời không khả dụng",
      ),
    ).toBeVisible();
  });
test("HR not synced is distinct from source unavailable", async ({ page }) => {
  await setup(page, "company", "AVAILABLE", "NOT_SYNCED");
  await page.goto("/hr/interns/" + userId);
  await expect(page.getByText("Chưa đồng bộ tiến độ")).toBeVisible();
  await expect(page.getByRole("heading", { name: "Nguyễn Văn An", level: 1 })).toBeVisible();
  await expect(page.getByText("Điểm cuối kỳ")).toHaveCount(0);
});
test("public detail rechecks authorization when opened again", async ({
  page,
}) => {
  const revoke = await setup(page, "public");
  await page.goto("/p/demo");
  await page.getByRole("button", { name: "Xem task đã nghiệm thu" }).click();
  await expect(page.getByText("API đặt phòng", { exact: true })).toBeVisible();
  await page.keyboard.press("Escape");
  revoke();
  await page.getByRole("button", { name: "Xem task đã nghiệm thu" }).click();
  await expect(page.getByRole("alert")).toContainText("Không tìm thấy");
  await expect(page.getByText("API đặt phòng", { exact: true })).toHaveCount(0);
});
