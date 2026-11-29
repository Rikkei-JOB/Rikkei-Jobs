import { test, expect, type Page } from "@playwright/test";

const userId = "30000000-0000-0000-0000-000000000005";
const companyId = "40000000-0000-0000-0000-000000000005";
const invitationId = "70000000-0000-0000-0000-000000000001";
const expiredId = "70000000-0000-0000-0000-000000000002";
const hrUserId = "80000000-0000-0000-0000-00000000000f";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,DELETE,OPTIONS",
};

const MESSAGE = "Chào bạn, mình thấy hồ sơ của bạn rất hợp với vị trí Backend Java bên mình, mong bạn xem qua.";

type Inv = Record<string, unknown>;

function invitation(overrides: Inv = {}): Inv {
  return {
    id: invitationId,
    jobId: "50000000-0000-0000-0000-000000000005",
    jobTitle: "Backend Developer Java",
    companyName: "RikkeiSoft",
    jobLevel: "JUNIOR",
    jobDeadline: "2027-01-03",
    message: MESSAGE,
    matchScore: 78,
    status: "SENT",
    expired: false,
    createdAt: "2026-11-20T00:00:00Z",
    respondedAt: null,
    applyHref: "/candidate/applications/new?jobId=50000000-0000-0000-0000-000000000005",
    ...overrides,
  };
}

interface State {
  items: Inv[];
  prefs: { pausedUntil: string | null; levels: string[]; blockedCompanies: { companyId: string; companyName: string; createdAt: string }[] };
  declined: { id: string; blockCompany: boolean }[];
  savedPrefs: unknown[];
}

async function signIn(page: Page) {
  await page.addInitScript(
    (user) => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })),
    { id: userId, fullName: "Nguyễn Văn An", email: "an@example.test", role: "CANDIDATE", companyId: null, mustChangePassword: false },
  );
}

async function mockApi(page: Page, state: State) {
  await page.route("**/api/v1/**", async (route) => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const path = new URL(route.request().url()).pathname;
    const method = route.request().method();

    if (path.endsWith("/auth/me")) {
      return route.fulfill({ headers: cors, json: { id: userId, fullName: "Nguyễn Văn An", role: "CANDIDATE", companyId: null } });
    }
    if (path.endsWith("/me/notifications")) {
      return route.fulfill({ headers: cors, json: { items: [], total: 0, page: 1, size: 10, unreadCount: 0 } });
    }
    if (path.endsWith("/me/invitation-prefs")) {
      if (method === "PUT") {
        const body = route.request().postDataJSON();
        state.savedPrefs.push(body);
        state.prefs = { ...state.prefs, pausedUntil: body.pausedUntil, levels: body.levels };
        return route.fulfill({ headers: cors, json: state.prefs });
      }
      return route.fulfill({ headers: cors, json: state.prefs });
    }
    if (path.includes("/me/invitation-blocks/")) {
      const id = path.split("/").pop()!;
      state.prefs.blockedCompanies = state.prefs.blockedCompanies.filter((c) => c.companyId !== id);
      return route.fulfill({ status: 204, headers: cors });
    }
    if (path.includes("/decline")) {
      const id = path.split("/").slice(-2)[0];
      const body = route.request().postDataJSON() ?? {};
      state.declined.push({ id, blockCompany: Boolean(body.blockCompany) });
      state.items = state.items.map((i) => (i.id === id ? { ...i, status: "DECLINED", respondedAt: "2026-11-21T00:00:00Z" } : i));
      if (body.blockCompany) {
        state.prefs.blockedCompanies = [{ companyId, companyName: "RikkeiSoft", createdAt: "2026-11-21T00:00:00Z" }];
      }
      return route.fulfill({ status: 204, headers: cors });
    }
    if (path.endsWith("/me/invitations")) {
      const pending = state.items.filter((i) => i.status === "SENT").length;
      return route.fulfill({ headers: cors, json: { items: state.items, total: state.items.length, page: 1, size: 10, pendingCount: pending } });
    }
    return route.fulfill({ status: 404, headers: cors, json: { code: "NOT_FOUND", message: "x" } });
  });
}

function freshState(): State {
  return {
    items: [invitation()],
    prefs: { pausedUntil: null, levels: [], blockedCompanies: [] },
    declined: [],
    savedPrefs: [],
  };
}

test("DN-03 ứng viên xem lời mời, không thấy danh tính người gửi", async ({ page }) => {
  await signIn(page);
  await mockApi(page, freshState());

  await page.goto("/candidate/invitations");

  await expect(page.getByText("RikkeiSoft")).toBeVisible();
  await expect(page.getByText("Backend Developer Java")).toBeVisible();
  await expect(page.getByText(MESSAGE)).toBeVisible();
  await expect(page.getByText("78%")).toBeVisible();
  await expect(page.locator("body")).not.toContainText(hrUserId);
});

test("DN-03 lời mời hết hạn không ứng tuyển được nhưng vẫn từ chối được", async ({ page }) => {
  await signIn(page);
  const state = freshState();
  state.items = [invitation({ id: expiredId, expired: true })];
  await mockApi(page, state);

  await page.goto("/candidate/invitations");

  await expect(page.getByText("Đã hết hạn nộp")).toBeVisible();
  await expect(page.getByTestId(`apply-${expiredId}`)).toHaveCount(0);
  // Không có nút từ chối thì lời mời hết hạn nằm lại mãi; ứng viên không có cách nào dọn hộp của mình.
  await expect(page.getByTestId(`decline-${expiredId}`)).toBeVisible();
});

test("DN-03 từ chối kèm chặn công ty", async ({ page }) => {
  await signIn(page);
  const state = freshState();
  await mockApi(page, state);

  await page.goto("/candidate/invitations");
  await page.getByTestId(`decline-${invitationId}`).click();

  // Đúng một ô tích, và nó không bắt buộc.
  const block = page.getByTestId("decline-block-company");
  await expect(block).toHaveCount(1);
  await block.check();
  await page.getByTestId("decline-submit").click();

  await expect(page.getByText("Đã từ chối")).toBeVisible();
  expect(state.declined).toEqual([{ id: invitationId, blockCompany: true }]);
});

test("DN-03 từ chối không cần nêu lý do", async ({ page }) => {
  await signIn(page);
  const state = freshState();
  await mockApi(page, state);

  await page.goto("/candidate/invitations");
  await page.getByTestId(`decline-${invitationId}`).click();
  await expect(page.getByTestId("decline-block-company")).not.toBeChecked();
  await page.getByTestId("decline-submit").click();

  await expect(page.getByText("Đã từ chối")).toBeVisible();
  expect(state.declined).toEqual([{ id: invitationId, blockCompany: false }]);
});

test("DN-03 tuỳ chọn nhận lời mời: tạm nghỉ, cấp độ và bỏ chặn", async ({ page }) => {
  await signIn(page);
  const state = freshState();
  state.prefs.blockedCompanies = [{ companyId, companyName: "RikkeiSoft", createdAt: "2026-11-21T00:00:00Z" }];
  await mockApi(page, state);

  await page.goto("/candidate/invitation-prefs");

  await page.getByTestId("pause-30").click();
  await page.getByTestId("level-FRESHER").check();
  await page.getByTestId("prefs-save").click();
  await expect(page.getByText("Đã lưu")).toBeVisible();

  const saved = state.savedPrefs.at(-1) as { pausedUntil: string | null; levels: string[] };
  expect(saved.pausedUntil).not.toBeNull();
  expect(saved.levels).toEqual(["FRESHER"]);

  await page.getByTestId(`unblock-${companyId}`).click();
  await expect(page.getByTestId(`unblock-${companyId}`)).toHaveCount(0);
});
