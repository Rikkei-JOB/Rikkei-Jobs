import { test, expect, type Page } from "@playwright/test";
import { chooseOption, expectOption } from "./select-menu";

type BranchStatus = "ACTIVE" | "INACTIVE";

interface MockBranch {
  id: string;
  name: string;
  city: string;
  address: string;
  status: BranchStatus;
  createdAt: string;
  updatedAt: string;
}

interface MockJob {
  id: string;
  companyId: string;
  title: string;
  position: string | null;
  level: string | null;
  type: string | null;
  quantity: number | null;
  city: string | null;
  address: string | null;
  branchId: string | null;
  branchName: string | null;
  workMode: string | null;
  salaryMin: number | null;
  salaryMax: number | null;
  description: string | null;
  requirements: string | null;
  benefits: string | null;
  deadline: string | null;
  status: string;
  rejectReason: string | null;
  reviewedAt: string | null;
  createdAt: string;
  updatedAt: string;
  skills: { skillId: string; required: boolean; minScore: number }[];
}

interface MockErrorResponse {
  status: number;
  body: unknown;
}

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,OPTIONS",
};

const ts = "2026-11-25T02:00:00Z";
const newJobId = "50000000-0000-0000-0000-0000000000a1";
const existingJobId = "50000000-0000-0000-0000-0000000000b2";

const branchA: MockBranch = { id: "b0000000-0000-0000-0000-00000000000a", name: "Chi nhánh Hà Nội", city: "Hà Nội", address: "Tầng 21, 1 Phạm Văn Bạch", status: "ACTIVE", createdAt: ts, updatedAt: ts };
const branchB: MockBranch = { id: "b0000000-0000-0000-0000-00000000000b", name: "Chi nhánh Đà Nẵng", city: "Đà Nẵng", address: "12 Nguyễn Văn Linh", status: "ACTIVE", createdAt: ts, updatedAt: ts };
const branchOff: MockBranch = { id: "b0000000-0000-0000-0000-00000000000c", name: "Chi nhánh cũ", city: "Huế", address: "5 Lê Lợi", status: "INACTIVE", createdAt: ts, updatedAt: ts };

const skills = [
  { id: "skill-java", code: "JAVA", name: "Java", group: "Backend", active: true },
  { id: "skill-sql", code: "SQL", name: "SQL", group: "Database", active: true },
];

interface FixtureOptions {
  branches?: MockBranch[];
  jobs?: MockJob[];
  branchesError?: MockErrorResponse;
}

/** Dựng JD đầy đủ trường của Job từ body POST/PUT, suy branchName từ danh sách chi nhánh. */
function jobFromBody(id: string, body: Record<string, unknown>, branches: MockBranch[], status = "DRAFT"): MockJob {
  const branchId = (body.branchId as string | null) ?? null;
  return {
    id,
    companyId: "company-1",
    title: String(body.title ?? ""),
    position: (body.position as string | null) ?? null,
    level: (body.level as string | null) ?? null,
    type: (body.type as string | null) ?? null,
    quantity: (body.quantity as number | null) ?? null,
    city: (body.city as string | null) ?? null,
    address: (body.address as string | null) ?? null,
    branchId,
    branchName: branches.find((b) => b.id === branchId)?.name ?? null,
    workMode: (body.workMode as string | null) ?? null,
    salaryMin: (body.salaryMin as number | null) ?? null,
    salaryMax: (body.salaryMax as number | null) ?? null,
    description: (body.description as string | null) ?? null,
    requirements: (body.requirements as string | null) ?? null,
    benefits: (body.benefits as string | null) ?? null,
    deadline: (body.deadline as string | null) ?? null,
    status,
    rejectReason: null,
    reviewedAt: null,
    createdAt: ts,
    updatedAt: ts,
    skills: (body.skills as MockJob["skills"]) ?? [],
  };
}

function baseJob(overrides: Partial<MockJob>): MockJob {
  return { ...jobFromBody(existingJobId, { title: "Java Developer" }, []), ...overrides };
}

/** Giả lập phiên HR và các API /api/v1/** cho form JD; ghi lại body và số lần gọi từng request. */
async function fixture(page: Page, options: FixtureOptions = {}) {
  const user = {
    id: "hr-workspace",
    role: "HR" as const,
    fullName: "Nguyễn Hoàng Minh Anh",
    companyId: "company-1",
    mustChangePassword: false,
    email: "hr@example.test",
  };
  const company = {
    id: "company-1",
    name: "Rikkei Technology",
    taxCode: "0101234567",
    logoUrl: null,
    status: "ACTIVE" as const,
    industry: "Công nghệ thông tin",
    city: "Hà Nội",
    website: "https://example.test",
    size: "201-1000",
    description: "Phát triển sản phẩm công nghệ và kết nối nhân tài.",
    address: "Hà Nội",
    createdAt: ts,
    updatedAt: ts,
  };

  const state = {
    branches: (options.branches ?? []).map((b) => ({ ...b })),
    jobs: new Map<string, MockJob>((options.jobs ?? []).map((j) => [j.id, j])),
    postBodies: [] as Record<string, unknown>[],
    putRequests: [] as { id: string; body: Record<string, unknown> }[],
    submitIds: [] as string[],
    postError: null as MockErrorResponse | null,
    branchesError: options.branchesError ?? null,
  };

  await page.addInitScript(
    (u) => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user: u }, version: 0 })),
    user,
  );

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const path = new URL(request.url()).pathname;
    const method = request.method();
    const json = (data: unknown, status = 200) => route.fulfill({ status, headers: cors, json: data });

    if (path.endsWith("/auth/me")) return json(user);
    if (path.endsWith("/skills")) return json(skills);
    if (path.endsWith("/companies/me/branches")) {
      return state.branchesError ? json(state.branchesError.body, state.branchesError.status) : json(state.branches);
    }
    if (path.endsWith("/companies/me")) return json(company);

    const submitMatch = path.match(/\/jobs\/([^/]+)\/submit$/);
    if (submitMatch && method === "POST") {
      state.submitIds.push(submitMatch[1]);
      const job = state.jobs.get(submitMatch[1]);
      return json({ ...(job ?? baseJob({ id: submitMatch[1] })), status: "PENDING" });
    }

    const jobMatch = path.match(/\/jobs\/([^/]+)$/);
    if (jobMatch && method === "GET") {
      const job = state.jobs.get(jobMatch[1]);
      return job ? json(job) : json({ code: "NOT_FOUND", message: "Không tìm thấy JD" }, 404);
    }
    if (jobMatch && method === "PUT") {
      const body = request.postDataJSON() as Record<string, unknown>;
      state.putRequests.push({ id: jobMatch[1], body });
      const current = state.jobs.get(jobMatch[1]);
      const saved = jobFromBody(jobMatch[1], body, state.branches, current?.status ?? "DRAFT");
      state.jobs.set(saved.id, saved);
      return json(saved);
    }
    if (path.endsWith("/jobs") && method === "POST") {
      const body = request.postDataJSON() as Record<string, unknown>;
      state.postBodies.push(body);
      if (state.postError) return json(state.postError.body, state.postError.status);
      const saved = jobFromBody(newJobId, body, state.branches);
      state.jobs.set(saved.id, saved);
      return json(saved);
    }
    return json({});
  });

  return state;
}

const branchField = (page: Page) => page.locator("#job-branchId");
const saveDraft = (page: Page) => page.getByRole("button", { name: "Lưu nháp", exact: true });

test("company without branches keeps manual city and address", async ({ page }) => {
  const state = await fixture(page);
  await page.goto("/hr/jobs/new");

  await expect(page.getByText("Công ty chưa có chi nhánh.")).toBeVisible();
  await expect(branchField(page)).toHaveCount(0);
  await expect(page.getByRole("link", { name: "Hồ sơ công ty" })).toHaveAttribute("href", "/hr/company");

  await page.locator("#job-title").fill("Backend Developer");
  await page.locator("#job-city").fill("Hải Phòng");
  await page.locator("#job-address").fill("1 Lạch Tray");
  await saveDraft(page).click();

  await expect.poll(() => state.postBodies.length).toBe(1);
  expect(state.postBodies[0]).toMatchObject({ branchId: null, city: "Hải Phòng", address: "1 Lạch Tray" });
});

test("choosing a branch fills and locks city and address", async ({ page }) => {
  const state = await fixture(page, { branches: [branchA, branchB, branchOff] });
  await page.goto("/hr/jobs/new");

  await expect(page.getByText("Chi nhánh *", { exact: true })).toBeVisible();
  await branchField(page).click();
  await expect(page.locator('[role="option"]:visible')).toHaveCount(3);
  await expect(page.locator('[role="option"][data-value=""]:visible')).toHaveText("Chưa chọn");
  await expect(page.locator(`[role="option"][data-value="${branchA.id}"]:visible`)).toBeVisible();
  await expect(page.locator(`[role="option"][data-value="${branchB.id}"]:visible`)).toBeVisible();
  await expect(page.locator(`[role="option"][data-value="${branchOff.id}"]`)).toHaveCount(0);
  await page.keyboard.press("Escape");

  await chooseOption(branchField(page), branchA.id);
  await expect(page.locator("#job-city")).toHaveValue(branchA.city);
  await expect(page.locator("#job-address")).toHaveValue(branchA.address);
  await expect(page.locator("#job-city")).toHaveAttribute("readonly", "");
  await expect(page.locator("#job-address")).toHaveAttribute("readonly", "");

  await page.locator("#job-title").fill("Backend Developer");
  await saveDraft(page).click();
  await expect.poll(() => state.postBodies.length).toBe(1);
  expect(state.postBodies[0]).toMatchObject({ branchId: branchA.id, city: branchA.city, address: branchA.address });
});

test("clearing the branch unlocks city and address", async ({ page }) => {
  const state = await fixture(page, { branches: [branchA, branchB] });
  await page.goto("/hr/jobs/new");

  await chooseOption(branchField(page), branchA.id);
  await expect(page.locator("#job-city")).toHaveAttribute("readonly", "");
  await chooseOption(branchField(page), "");

  await expect(page.locator("#job-city")).not.toHaveAttribute("readonly", "");
  await expect(page.locator("#job-address")).not.toHaveAttribute("readonly", "");
  await expect(page.locator("#job-city")).toHaveValue(branchA.city);
  await expect(page.locator("#job-address")).toHaveValue(branchA.address);

  await page.locator("#job-address").fill("99 Địa chỉ sửa tay");
  await page.locator("#job-title").fill("Backend Developer");
  await saveDraft(page).click();
  await expect.poll(() => state.postBodies.length).toBe(1);
  expect(state.postBodies[0]).toMatchObject({ branchId: null, city: branchA.city, address: "99 Địa chỉ sửa tay" });
});

test("submit without branch is blocked on the client when the company has active branches", async ({ page }) => {
  const state = await fixture(page, { branches: [branchA] });
  await page.goto("/hr/jobs/new");

  await page.locator("#job-title").fill("Backend Developer");
  await page.getByRole("button", { name: "Tiếp: Kỹ năng →" }).click();
  await page.getByRole("button", { name: "Gửi duyệt", exact: true }).click();

  await expect(page.getByText("Vui lòng chọn chi nhánh", { exact: true })).toBeVisible();
  await expect(branchField(page)).toBeVisible();
  expect(state.postBodies).toHaveLength(0);
  expect(state.putRequests).toHaveLength(0);
  expect(state.submitIds).toHaveLength(0);
});

test("server branchId error lands under the branch field", async ({ page }) => {
  const state = await fixture(page, { branches: [branchA] });
  state.postError = {
    status: 400,
    body: {
      code: "VALIDATION_ERROR",
      message: "Dữ liệu không hợp lệ",
      errors: { branchId: "Chi nhánh đã ngừng hoạt động, vui lòng chọn chi nhánh khác" },
    },
  };
  await page.goto("/hr/jobs/new");

  await chooseOption(branchField(page), branchA.id);
  await page.locator("#job-title").fill("Backend Developer");
  await saveDraft(page).click();

  await expect.poll(() => state.postBodies.length).toBe(1);
  await expect(page.locator("#job-branchId-error")).toHaveText("Chi nhánh đã ngừng hoạt động, vui lòng chọn chi nhánh khác");
});

test("job on a now-inactive branch shows its name, keeps saving drafts, blocks submit", async ({ page }) => {
  const job = baseJob({
    id: existingJobId,
    title: "Java Developer",
    branchId: branchOff.id,
    branchName: branchOff.name,
    city: branchOff.city,
    address: branchOff.address,
    status: "DRAFT",
  });
  const state = await fixture(page, { branches: [branchA, branchOff], jobs: [job] });
  await page.goto(`/hr/jobs/${existingJobId}`);

  await expect(branchField(page)).toContainText("Chi nhánh cũ (đã ngừng hoạt động)");
  await expect(branchField(page)).not.toContainText(branchOff.id);
  await expect(page.getByText("Chi nhánh này đã ngừng hoạt động. Chọn chi nhánh khác trước khi gửi duyệt.")).toBeVisible();

  await saveDraft(page).click();
  await expect.poll(() => state.putRequests.length).toBe(1);
  expect(state.putRequests[0].id).toBe(existingJobId);
  expect(state.putRequests[0].body).toMatchObject({ branchId: branchOff.id });

  await page.getByRole("button", { name: "Tiếp: Kỹ năng →" }).click();
  await page.getByRole("button", { name: "Gửi duyệt", exact: true }).click();
  await expect(page.locator("#job-branchId-error")).toHaveText("Chi nhánh đã ngừng hoạt động, vui lòng chọn chi nhánh khác");
  expect(state.submitIds).toHaveLength(0);
  expect(state.putRequests).toHaveLength(1);
});

test("approved job without branch is blocked from resubmit when the company has active branches", async ({ page }) => {
  const job = baseJob({
    id: existingJobId,
    title: "Java Developer",
    position: "Backend Developer",
    level: "JUNIOR",
    type: "FULLTIME",
    quantity: 2,
    city: "Hà Nội",
    address: "1 Phạm Văn Bạch",
    workMode: "ONSITE",
    deadline: "2030-12-31",
    description: "Phát triển dịch vụ backend.",
    branchId: null,
    branchName: null,
    status: "APPROVED",
    skills: [{ skillId: "skill-java", required: true, minScore: 40 }],
  });
  const state = await fixture(page, { branches: [branchA], jobs: [job] });
  await page.goto(`/hr/jobs/${existingJobId}`);

  await expectOption(branchField(page), "");
  await expect(branchField(page)).toContainText("Chưa chọn");
  await page.getByRole("button", { name: "Lưu và gửi duyệt lại", exact: true }).click();

  await expect(page.getByText("Vui lòng chọn chi nhánh", { exact: true })).toBeVisible();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  expect(state.postBodies).toHaveLength(0);
  expect(state.putRequests).toHaveLength(0);
  expect(state.submitIds).toHaveLength(0);
});

test("branch list failing to load does not mislabel an active branch as inactive", async ({ page }) => {
  const job = baseJob({
    id: existingJobId,
    title: "Java Developer",
    branchId: branchA.id,
    branchName: branchA.name,
    city: branchA.city,
    address: branchA.address,
    status: "DRAFT",
  });
  await fixture(page, {
    jobs: [job],
    branchesError: { status: 500, body: { code: "INTERNAL_ERROR", message: "Lỗi máy chủ" } },
  });
  await page.goto(`/hr/jobs/${existingJobId}`);

  // Form vẫn nạp được dù danh sách chi nhánh lỗi.
  await expect(page.locator("#job-title")).toHaveValue("Java Developer");

  // Chưa biết trạng thái chi nhánh thì không được gắn nhãn "đã ngừng hoạt động" hay hiện cảnh báo.
  await expect(branchField(page)).toContainText(branchA.name);
  await expect(branchField(page)).not.toContainText("(đã ngừng hoạt động)");
  await expect(
    page.getByText("Chi nhánh này đã ngừng hoạt động. Chọn chi nhánh khác trước khi gửi duyệt."),
  ).toHaveCount(0);

  // Địa điểm đã chụp vẫn hiển thị chỉ đọc.
  await expect(page.locator("#job-city")).toHaveValue(branchA.city);
  await expect(page.locator("#job-city")).toHaveAttribute("readonly", "");
});
