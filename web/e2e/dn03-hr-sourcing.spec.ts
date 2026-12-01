import { test, expect, type Page } from "@playwright/test";

const companyId = "40000000-0000-0000-0000-000000000003";
const jobId = "50000000-0000-0000-0000-000000000003";
const hopId = "60000000-0000-0000-0000-000000000001";
const chanId = "60000000-0000-0000-0000-000000000002";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,DELETE,OPTIONS",
};

type Card = Record<string, unknown>;

function card(overrides: Card): Card {
  return {
    userId: hopId,
    fullName: "Nguyễn Văn An",
    avatarUrl: null,
    headline: "Fresher Java",
    program: "IOC",
    className: "K62-CNTT",
    matchScore: 78,
    belowMinimum: false,
    met: [{ skill: "Java", required: true, minScore: 70, candidateScore: 82 }],
    missing: [{ skill: "SQL", required: true, minScore: 90, candidateScore: 81 }],
    shortlisted: false,
    invited: false,
    applied: false,
    invitable: true,
    invitableReason: null,
    ...overrides,
  };
}

async function signIn(page: Page) {
  await page.addInitScript(
    (user) => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })),
    { id: "hr-user", fullName: "HR A", email: "hr@example.test", role: "HR", companyId, mustChangePassword: false },
  );
}

interface State {
  items: Card[];
  shortlist: Card[];
  noSkills?: boolean;
  invited: { candidateId: string; message: string }[];
  /** NT-16: query string của mọi lần gọi API tìm, để kiểm tra không gửi request theo từng phím. */
  searches?: string[];
}

/** Như backend (NT-16): không phân biệt hoa thường và dấu tiếng Việt. */
const fold = (value: string) => value.normalize("NFD").replace(/\p{M}/gu, "").replace(/đ/gi, "d").toLowerCase();

async function mockApi(page: Page, state: State) {
  await page.route("**/api/v1/**", async (route) => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const url = new URL(route.request().url());
    const path = url.pathname;

    if (path.endsWith("/auth/me")) {
      return route.fulfill({ headers: cors, json: { id: "hr-user", fullName: "HR A", role: "HR", companyId } });
    }
    if (path.endsWith("/skills")) {
      return route.fulfill({ headers: cors, json: [{ id: "s1", code: "JAVA", name: "Java" }, { id: "s2", code: "SQL", name: "SQL" }] });
    }
    if (path.endsWith(`/jobs/${jobId}`)) {
      return route.fulfill({ headers: cors, json: { id: jobId, title: "Backend Developer Java", level: "JUNIOR", status: "APPROVED", deadline: "2027-01-03" } });
    }
    if (path.endsWith(`/jobs/${jobId}/candidates`)) {
      state.searches?.push(url.search);
      const min = Number(url.searchParams.get("minScore") ?? 0);
      const q = fold(url.searchParams.get("q") ?? "");
      // Backend sắp theo điểm khớp giảm dần (Task 7); fixture phải mô phỏng đúng thứ tự đó,
      // còn assertion dưới canh cho giao diện không tự ý xáo lại.
      const items = state.items
        .filter((c) => (c.matchScore as number) >= min)
        .filter((c) => !q || fold(`${c.fullName} ${c.headline}`).includes(q))
        .slice()
        .sort((a, b) => (b.matchScore as number) - (a.matchScore as number));
      return route.fulfill({ headers: cors, json: { items, total: items.length, page: 1, size: 20, truncated: false, noSkills: state.noSkills ?? false } });
    }
    if (path.endsWith(`/jobs/${jobId}/shortlist`)) {
      return route.fulfill({ headers: cors, json: { items: state.shortlist, total: state.shortlist.length, page: 1, size: 20, truncated: false, noSkills: false } });
    }
    if (path.includes(`/jobs/${jobId}/invite/`)) {
      const candidateId = path.split("/").pop()!;
      const body = route.request().postDataJSON();
      state.invited.push({ candidateId, message: body.message });
      state.items = state.items.map((c) => (c.userId === candidateId ? { ...c, invited: true, invitable: false, invitableReason: "ALREADY_INVITED" } : c));
      return route.fulfill({ status: 201, headers: cors, json: { invitationId: "inv-1", status: "SENT" } });
    }
    if (path.includes(`/jobs/${jobId}/shortlist/`)) {
      const candidateId = path.split("/").pop()!;
      if (route.request().method() === "POST") {
        state.items = state.items.map((c) => (c.userId === candidateId ? { ...c, shortlisted: true } : c));
        state.shortlist = state.items.filter((c) => c.shortlisted);
        return route.fulfill({ status: 201, headers: cors, json: { shortlisted: true } });
      }
      state.items = state.items.map((c) => (c.userId === candidateId ? { ...c, shortlisted: false } : c));
      state.shortlist = state.items.filter((c) => c.shortlisted);
      return route.fulfill({ status: 204, headers: cors });
    }
    return route.fulfill({ status: 404, headers: cors, json: { code: "NOT_FOUND", message: "x" } });
  });
}

test("DN-03 HR tìm ứng viên, lọc theo điểm và quan tâm", async ({ page }) => {
  await signIn(page);
  const state: State = {
    items: [card({ matchScore: 64, fullName: "Trần Thị Bình", userId: chanId }), card({ matchScore: 78 })],
    shortlist: [],
    invited: [],
  };
  await mockApi(page, state);

  await page.goto(`/hr/jobs/${jobId}/candidates`);

  // Sắp theo điểm khớp giảm dần.
  const names = page.getByTestId("candidate-name");
  await expect(names.first()).toHaveText("Nguyễn Văn An");
  await expect(names.nth(1)).toHaveText("Trần Thị Bình");

  // Lọc điểm tối thiểu 70 thì người 64% biến mất.
  await page.getByTestId("min-score").fill("70");
  await expect(names).toHaveCount(1);
  await expect(names.first()).toHaveText("Nguyễn Văn An");

  // Quan tâm rồi xem ở tab Quan tâm.
  await page.getByTestId(`shortlist-${hopId}`).click();
  await expect(page.getByTestId(`shortlist-${hopId}`)).toHaveAttribute("data-shortlisted", "true");
  await page.getByRole("tab", { name: /Quan tâm/ }).click();
  await expect(page.getByTestId("candidate-name")).toHaveCount(1);
});

test("NT-16 ô tìm và điểm tối thiểu chỉ gửi request khi ngừng gõ", async ({ page }) => {
  await signIn(page);
  const state: State = {
    items: [card({ matchScore: 64, fullName: "Trần Thị Bình", userId: chanId }), card({ matchScore: 78 })],
    shortlist: [],
    invited: [],
    searches: [],
  };
  await mockApi(page, state);
  await page.goto(`/hr/jobs/${jobId}/candidates`);
  const names = page.getByTestId("candidate-name");
  await expect(names).toHaveCount(2);
  const before = state.searches!.length;

  // Gõ từng phím (10 ký tự, cách nhau 40ms < 300ms debounce): chỉ một request với giá trị cuối.
  await page.getByTestId("candidate-query").pressSequentially("nguyen van", { delay: 40 });
  await expect(names).toHaveCount(1);
  await expect(names.first()).toHaveText("Nguyễn Văn An");
  const typed = state.searches!.slice(before);
  expect(typed).toHaveLength(1);
  expect(new URLSearchParams(typed[0]).get("q")).toBe("nguyen van");

  // Xoá ô tìm: kết quả cũ lấy lại từ bộ đệm của React Query (có thể không gọi lại API).
  await page.getByTestId("candidate-query").fill("");
  await expect(names).toHaveCount(2);

  // Ô điểm: gõ "70" chỉ gửi giá trị cuối, không gửi "7" ở giữa.
  const cleared = state.searches!.length;
  await page.getByTestId("min-score").fill("");
  await page.getByTestId("min-score").pressSequentially("70", { delay: 40 });
  await expect(names).toHaveCount(1);
  const scored = state.searches!.slice(cleared).filter((search) => new URLSearchParams(search).get("minScore") === "7");
  expect(scored).toHaveLength(0);
});

test("DN-03 hộp mời bắt buộc lời nhắn đủ dài", async ({ page }) => {
  await signIn(page);
  const state: State = { items: [card({})], shortlist: [], invited: [] };
  await mockApi(page, state);

  await page.goto(`/hr/jobs/${jobId}/candidates`);
  await page.getByTestId(`invite-${hopId}`).click();

  const send = page.getByTestId("invite-submit");
  await page.getByTestId("invite-message").fill("Quá ngắn");
  await send.click();
  await expect(page.getByText("Lời nhắn phải từ 50 đến 500 ký tự")).toBeVisible();
  expect(state.invited).toHaveLength(0);

  const message = "Chào bạn, mình thấy hồ sơ của bạn rất hợp với vị trí Backend Java bên mình, mong bạn xem qua.";
  await page.getByTestId("invite-message").fill(message);
  await send.click();

  await expect(page.getByTestId(`invite-${hopId}`)).toBeHidden();
  expect(state.invited).toEqual([{ candidateId: hopId, message }]);
});

test("DN-03 ứng viên không nhận lời mời hiện câu trung tính", async ({ page }) => {
  await signIn(page);
  await mockApi(page, {
    items: [card({ invitable: false, invitableReason: "NOT_ACCEPTING" })],
    shortlist: [],
    invited: [],
  });

  await page.goto(`/hr/jobs/${jobId}/candidates`);

  await expect(page.getByText("Ứng viên hiện không nhận lời mời")).toBeVisible();
  await expect(page.getByTestId(`invite-${hopId}`)).toBeHidden();
});

test("DN-03 JD chưa có kỹ năng hiện màn trống kèm lối sang bước kỹ năng", async ({ page }) => {
  await signIn(page);
  await mockApi(page, { items: [], shortlist: [], noSkills: true, invited: [] });

  await page.goto(`/hr/jobs/${jobId}/candidates`);

  await expect(page.getByText("JD chưa có kỹ năng bắt buộc")).toBeVisible();
  await expect(page.getByRole("link", { name: /Thêm kỹ năng/ })).toBeVisible();
});

test("DN-03 không có nút mời hàng loạt", async ({ page }) => {
  await signIn(page);
  await mockApi(page, { items: [card({}), card({ userId: chanId, fullName: "Trần Thị Bình" })], shortlist: [], invited: [] });

  await page.goto(`/hr/jobs/${jobId}/candidates`);

  await expect(page.getByTestId("candidate-name")).toHaveCount(2);
  await expect(page.getByRole("checkbox")).toHaveCount(0);
  await expect(page.getByRole("button", { name: /mời tất cả|mời hàng loạt/i })).toHaveCount(0);
});
