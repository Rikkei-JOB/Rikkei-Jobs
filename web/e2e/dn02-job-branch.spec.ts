import { test, expect, type Locator, type Page } from "@playwright/test";

interface MockProvince {
  code: string;
  name: string;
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
  provinces: MockProvince[];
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

/** Danh mục tỉnh/thành giả lập cho GET /companies/provinces. */
const provinces: MockProvince[] = [
  { code: "HA_NOI", name: "Hà Nội" },
  { code: "DA_NANG", name: "Đà Nẵng" },
  { code: "HO_CHI_MINH", name: "Hồ Chí Minh" },
];

/** Tên tỉnh theo mã (backend tự ghép `city` từ các tỉnh). */
const provinceName = (code: string) => provinces.find((p) => p.code === code)?.name ?? code;

const skills = [
  { id: "skill-java", code: "JAVA", name: "Java", group: "Backend", active: true },
  { id: "skill-sql", code: "SQL", name: "SQL", group: "Database", active: true },
];

interface FixtureOptions {
  jobs?: MockJob[];
  provincesFail?: boolean;
}

/** Dựng JD đầy đủ trường của Job từ body POST/PUT: đọc provinceCodes, trả provinces và city ghép bằng ", ". */
function jobFromBody(id: string, body: Record<string, unknown>, status = "DRAFT"): MockJob {
  const codes = (body.provinceCodes as string[] | undefined) ?? [];
  return {
    id,
    companyId: "company-1",
    title: String(body.title ?? ""),
    position: (body.position as string | null) ?? null,
    level: (body.level as string | null) ?? null,
    type: (body.type as string | null) ?? null,
    quantity: (body.quantity as number | null) ?? null,
    city: codes.length ? codes.map(provinceName).join(", ") : null,
    provinces: codes.map((code) => ({ code, name: provinceName(code) })),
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
  return { ...jobFromBody(existingJobId, { title: "Java Developer" }), ...overrides };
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
    jobs: new Map<string, MockJob>((options.jobs ?? []).map((j) => [j.id, j])),
    postBodies: [] as Record<string, unknown>[],
    putRequests: [] as { id: string; body: Record<string, unknown> }[],
    submitIds: [] as string[],
    postError: null as MockErrorResponse | null,
    // Bật để GET /companies/provinces trả 500 (kiểm lỗi tải danh sách).
    provincesFail: options.provincesFail ?? false,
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
    if (path.endsWith("/companies/provinces")) {
      return state.provincesFail ? json({ code: "INTERNAL_ERROR", message: "Lỗi máy chủ" }, 500) : json(provinces);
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
      const saved = jobFromBody(jobMatch[1], body, current?.status ?? "DRAFT");
      state.jobs.set(saved.id, saved);
      return json(saved);
    }
    if (path.endsWith("/jobs") && method === "POST") {
      const body = request.postDataJSON() as Record<string, unknown>;
      state.postBodies.push(body);
      if (state.postError) return json(state.postError.body, state.postError.status);
      const saved = jobFromBody(newJobId, body);
      state.jobs.set(saved.id, saved);
      return json(saved);
    }
    return json({});
  });

  return state;
}

const provinceField = (page: Page) => page.locator("#job-provinceCodes");
const provinceError = (page: Page) => page.locator("#job-provinceCodes-error");
const saveDraft = (page: Page) => page.getByRole("button", { name: "Lưu nháp", exact: true });
const removeChip = (page: Page, name: string) => page.getByRole("button", { name: `Bỏ chọn ${name}`, exact: true });
const legacyHint = (page: Page, city: string) => page.getByText(`JD này đang ghi địa điểm cũ: ${city}`);

/** Chọn MỘT tỉnh trong ô nhiều lựa chọn: bấm ô, gõ để lọc, bấm mục có đúng tên; danh sách vẫn mở nên gọi lần nữa để chọn thêm tỉnh. */
async function chooseProvince(page: Page, name: string, query = name) {
  const input: Locator = provinceField(page);
  await input.click();
  if (query) await input.fill(query);
  await page.getByRole("option", { name, exact: true }).click();
}

test("creates a draft with several provinces", async ({ page }) => {
  const state = await fixture(page);
  await page.goto("/hr/jobs/new");

  await chooseProvince(page, "Hà Nội");
  await chooseProvince(page, "Đà Nẵng");
  await expect(removeChip(page, "Hà Nội")).toBeVisible();
  await expect(removeChip(page, "Đà Nẵng")).toBeVisible();

  await page.locator("#job-title").fill("Backend Developer");
  await saveDraft(page).click();

  await expect.poll(() => state.postBodies.length).toBe(1);
  expect(state.postBodies[0].provinceCodes).toEqual(["HA_NOI", "DA_NANG"]);
  // Body không còn các trường địa điểm cũ.
  for (const key of ["city", "address", "branchId"]) expect(state.postBodies[0]).not.toHaveProperty(key);
});

test("removing a province chip updates the payload", async ({ page }) => {
  const state = await fixture(page);
  await page.goto("/hr/jobs/new");

  await chooseProvince(page, "Hà Nội");
  await chooseProvince(page, "Đà Nẵng");
  await removeChip(page, "Hà Nội").click();
  await expect(removeChip(page, "Hà Nội")).toHaveCount(0);
  await expect(removeChip(page, "Đà Nẵng")).toBeVisible();

  await page.locator("#job-title").fill("Backend Developer");
  await saveDraft(page).click();

  await expect.poll(() => state.postBodies.length).toBe(1);
  expect(state.postBodies[0].provinceCodes).toEqual(["DA_NANG"]);
});

test("submit without province is blocked", async ({ page }) => {
  const state = await fixture(page);
  await page.goto("/hr/jobs/new");

  await page.locator("#job-title").fill("Backend Developer");
  await page.getByRole("button", { name: "Tiếp: Kỹ năng →" }).click();
  await page.getByRole("button", { name: "Gửi duyệt", exact: true }).click();

  await expect(provinceError(page)).toHaveText("Vui lòng chọn ít nhất một tỉnh/thành");
  expect(state.postBodies).toHaveLength(0);
  expect(state.putRequests).toHaveLength(0);
  expect(state.submitIds).toHaveLength(0);
});

test("server error lands on the provinces field", async ({ page }) => {
  const state = await fixture(page);
  state.postError = {
    status: 400,
    body: {
      code: "VALIDATION_ERROR",
      message: "Dữ liệu không hợp lệ",
      errors: { provinceCodes: "Tỉnh/thành không hợp lệ" },
    },
  };
  await page.goto("/hr/jobs/new");

  await chooseProvince(page, "Hà Nội");
  await page.locator("#job-title").fill("Backend Developer");
  await saveDraft(page).click();

  await expect.poll(() => state.postBodies.length).toBe(1);
  await expect(provinceError(page)).toHaveText("Tỉnh/thành không hợp lệ");
  await expect(provinceField(page)).toHaveAttribute("aria-describedby", "job-provinceCodes-error");
});

test("legacy job without provinces shows the old location hint", async ({ page }) => {
  const job = baseJob({ id: existingJobId, title: "Java Developer", city: "Bình Dương", provinces: [], status: "DRAFT" });
  const state = await fixture(page, { jobs: [job] });
  await page.goto(`/hr/jobs/${existingJobId}`);

  await expect(legacyHint(page, "Bình Dương")).toBeVisible();

  // Chưa chọn tỉnh thì gửi duyệt bị chặn.
  await page.getByRole("button", { name: "Tiếp: Kỹ năng →" }).click();
  await page.getByRole("button", { name: "Gửi duyệt", exact: true }).click();
  await expect(provinceError(page)).toHaveText("Vui lòng chọn ít nhất một tỉnh/thành");
  expect(state.submitIds).toHaveLength(0);
  expect(state.putRequests).toHaveLength(0);

  // Chọn tỉnh xong thì dòng nhắc biến mất.
  await chooseProvince(page, "Đà Nẵng");
  await expect(legacyHint(page, "Bình Dương")).toHaveCount(0);
});

test("existing job loads its provinces", async ({ page }) => {
  const job = baseJob({
    id: existingJobId,
    title: "Java Developer",
    city: "Hà Nội, Đà Nẵng",
    provinces: [provinces[0], provinces[1]],
    status: "DRAFT",
  });
  await fixture(page, { jobs: [job] });
  await page.goto(`/hr/jobs/${existingJobId}`);

  await expect(removeChip(page, "Hà Nội")).toBeVisible();
  await expect(removeChip(page, "Đà Nẵng")).toBeVisible();
  await expect(legacyHint(page, "Hà Nội, Đà Nẵng")).toHaveCount(0);
  // Ô xem trước ghép tên tỉnh theo thứ tự đã chọn.
  await expect(page.getByText("Hà Nội, Đà Nẵng", { exact: false })).toBeVisible();
});

test("province list failure blocks nothing but shows retry", async ({ page }) => {
  const state = await fixture(page, { provincesFail: true });
  await page.goto("/hr/jobs/new");

  await expect(page.getByText("Không tải được danh sách tỉnh/thành")).toBeVisible();
  await expect(page.getByRole("button", { name: "Thử lại", exact: true })).toBeVisible();
  // Lỗi tải danh mục không chặn phần còn lại của form.
  await page.locator("#job-title").fill("Backend Developer");
  await expect(page.locator("#job-title")).toHaveValue("Backend Developer");

  // Mock thành công trở lại, bấm "Thử lại" thì chọn được tỉnh.
  state.provincesFail = false;
  await page.getByRole("button", { name: "Thử lại", exact: true }).click();
  await chooseProvince(page, "Hà Nội");
  await expect(removeChip(page, "Hà Nội")).toBeVisible();
});
