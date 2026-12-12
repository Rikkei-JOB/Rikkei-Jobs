import { test, expect, type Page } from "@playwright/test";
import { readFile, mkdir } from "node:fs/promises";
import path from "node:path";
test.skip(
  process.env.TT03_LIVE !== "1",
  "Run only against the isolated seeded TT-03 stack",
);
test.setTimeout(120_000);
test.use({
  baseURL:
    process.env.TT03_WEB_URL ||
    `http://localhost:${process.env.PLAYWRIGHT_PORT || 13103}`,
});
const api = process.env.TT03_API_URL || "http://localhost:18080/api/v1";
const mock = process.env.TT03_MOCK_URL || "http://localhost:19000";
async function state() {
  return JSON.parse(
    await readFile(path.resolve("../.runtime/tt03/sessions.json"), "utf8"),
  );
}
async function session(page: Page, s: { token: string; user: unknown }) {
  await page.addInitScript(
    (s) =>
      localStorage.setItem(
        "rikkei-jobs-auth",
        JSON.stringify({ state: s, version: 0 }),
      ),
    s,
  );
}
async function capture(page: Page, name: string) {
  await mkdir("../docs/screenshots/TT-03", { recursive: true });
  await page.evaluate(() => document.fonts.ready);
  for (const width of [1440, 768, 360]) {
    await page.setViewportSize({ width, height: 1000 });
    await expect
      .poll(() =>
        page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
      )
      .toBe(true);
    await page.screenshot({
      path: `../docs/screenshots/TT-03/${name}-${width}.png`,
      fullPage: (await page.getByRole("dialog").count()) === 0,
    });
  }
}
test("live candidate profile shows synced result and accepted tasks", async ({
  page,
}) => {
  const s = await state();
  await session(page, s.candidate1);
  await page.goto("/candidate/profile");
  const region = page.getByRole("region", { name: "Thực tập IOC" });
  await expect(region.getByText("3 task đã nghiệm thu")).toBeVisible();
  await capture(page, "candidate");
  await region.getByRole("button", { name: "Xem task đã nghiệm thu" }).click();
  await expect(
    page
      .getByRole("dialog")
      .getByText("TT-03: Hoàn thành tốt đề tài và phối hợp nhóm."),
  ).toBeVisible();
  await page.screenshot({
    path: "../docs/screenshots/TT-03/candidate-tasks.png",
    fullPage: (await page.getByRole("dialog").count()) === 0,
  });
});
test("live public token has mentor name and tasks without contact fields", async ({
  page,
  request,
}) => {
  const s = await state();
  const token = new URL(s.publicUrl).pathname.split("/").pop();
  const profile = await request.get(api + "/profile/public/" + token);
  expect(profile.status()).toBe(200);
  const data = await profile.json();
  expect(data.iocInternships).toHaveLength(1);
  expect(data.iocInternships[0].mentorName).toBe("Phạm Quốc Dũng");
  expect(JSON.stringify(data)).not.toContain("mentorEmail");
  await page.goto("/p/" + token);
  await expect(page.getByText("Đã xác thực từ lms-pm")).toBeVisible();
  await page.getByRole("button", { name: "Xem task đã nghiệm thu" }).click();
  await expect(
    page
      .getByRole("dialog")
      .getByText("API đặt phòng và kiểm trùng lịch", { exact: true }),
  ).toBeVisible();
  await capture(page, "public-tasks");
});
test("live HR chart matches seed and other company receives 404", async ({
  page,
  request,
}) => {
  const s = await state();
  const login = await request.post(api + "/auth/login", {
    data: { email: "hr1@rikkeijobs.test", password: "Test@123" },
  });
  expect(login.status()).toBe(200);
  const hr = await login.json();
  await session(page, { token: hr.accessToken, user: hr.user });
  const result = await request.get(api + "/companies/me/interns/" + s.userId, {
    headers: { Authorization: "Bearer " + hr.accessToken },
  });
  expect(result.status()).toBe(200);
  const detail = (await result.json()).progress;
  expect(detail.summary).toEqual({
    acceptedTaskCount: 3,
    provisionalScore: 8.5,
  });
  expect(detail.weeklyAcceptedTasks).toHaveLength(8);
  expect(
    detail.weeklyAcceptedTasks.map(
      (w: { acceptedTaskCount: number }) => w.acceptedTaskCount,
    ),
  ).toEqual([0, 0, 1, 0, 1, 0, 1, 0]);
  await page.goto("/hr/interns/" + s.userId);
  await expect(
    page.getByRole("img", { name: "Task nghiệm thu theo tuần" }),
  ).toBeVisible();
  await expect(
    page.getByText("TT-03: Hoàn thành tốt đề tài và phối hợp nhóm."),
  ).toBeVisible();
  await capture(page, "hr-progress");
  const hr2 = await (
    await request.post(api + "/auth/login", {
      data: { email: "hr2@rikkeijobs.test", password: "Test@123" },
    })
  ).json();
  const forbidden = await request.get(
    api + "/companies/me/interns/" + s.userId,
    { headers: { Authorization: "Bearer " + hr2.accessToken } },
  );
  expect(forbidden.status()).toBe(404);
});
test("live pending period still counts unscored tasks and zero scores", async ({
  page,
  request,
}) => {
  const s = await state();
  const hr2 = await (
    await request.post(api + "/auth/login", {
      data: { email: "hr2@rikkeijobs.test", password: "Test@123" },
    })
  ).json();
  await session(page, { token: hr2.accessToken, user: hr2.user });
  const url = "/companies/me/interns/" + s.candidate3.user.id;
  const response = await request.get(api + url, {
    headers: { Authorization: "Bearer " + hr2.accessToken },
  });
  const d = (await response.json()).progress;
  expect(d.finalScore).toBeNull();
  expect(d.summary).toEqual({ acceptedTaskCount: 3, provisionalScore: 3.5 });
  expect(d.tasks.items).toHaveLength(3);
  expect(
    d.tasks.items.some(
      (t: { title: string }) => t.title === "Task chưa nghiệm thu",
    ),
  ).toBe(false);
  await page.goto("/hr/interns/" + s.candidate3.user.id);
  await expect(page.getByText("Đang thực tập", { exact: true })).toBeVisible();
  await capture(page, "hr-pending");
});
test("live withdrawal revokes token task access and publication can be restored", async ({
  request,
}) => {
  const s = await state();
  const token = new URL(s.publicUrl).pathname.split("/").pop();
  const headers = { Authorization: "Bearer " + s.candidate1.token };
  const cards = await (
    await request.get(api + "/profiles/me/internships", { headers })
  ).json();
  try {
    expect(
      (await request.post(api + "/profiles/me/withdraw", { headers })).status(),
    ).toBe(200);
    expect(
      (
        await request.get(
          api + "/profile/public/" + token + "/internships/" + cards[0].id,
        )
      ).status(),
    ).toBe(404);
    expect(
      (await (await request.get(api + "/profile/public/" + token)).json())
        .visible,
    ).toBe(false);
  } finally {
    const publish = await request.post(api + "/profiles/me/publish", {
      headers,
      data: { consent: true },
    });
    expect(publish.status()).toBe(200);
    const ticket = await (
      await request.post(mock + "/lms/sso/tickets", {
        headers: { "X-Service-Key": "dev-key" },
        data: { lmsUserId: "lms-st-001" },
      })
    ).json();
    const staff = await (
      await request.post(api + "/auth/sso", { data: { ticket: ticket.ticket } })
    ).json();
    expect(
      (
        await request.post(api + "/staff/profiles/" + s.userId + "/approve", {
          headers: { Authorization: "Bearer " + staff.accessToken },
        })
      ).status(),
    ).toBe(200);
  }
});
