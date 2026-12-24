import { test, expect, type Locator, type Page } from "@playwright/test";
import type { JobLevel, JobSkill, JobStatus, JobType, WorkMode } from "../src/interface/job";

interface MockProvince {
  code: string;
  name: string;
}

interface MockJob {
  id: string;
  companyId: string;
  title: string;
  position: string | null;
  level: JobLevel | null;
  type: JobType | null;
  quantity: number | null;
  city: string | null;
  address: string | null;
  branchId: string | null;
  branchName: string | null;
  provinces: MockProvince[];
  workMode: WorkMode | null;
  salaryMin: number | null;
  salaryMax: number | null;
  description: string | null;
  requirements: string | null;
  benefits: string | null;
  deadline: string | null;
  status: JobStatus;
  rejectReason: string | null;
  reviewedAt: string | null;
  createdAt: string;
  updatedAt: string;
  skills: JobSkill[];
}

interface MockPublicJob {
  id: string;
  title: string;
  position: string | null;
  level: JobLevel | null;
  type: JobType | null;
  quantity: number | null;
  city: string | null;
  address: string | null;
  workMode: WorkMode | null;
  salaryMin: number | null;
  salaryMax: number | null;
  description: string | null;
  requirements: string | null;
  benefits: string | null;
  deadline: string | null;
  createdAt: string;
  skills: JobSkill[];
  company: {
    id: string;
    name: string;
    logoUrl: string | null;
    industry: string | null;
    size: string | null;
    city: string | null;
  };
}

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,OPTIONS",
};

const ts = "2026-11-25T02:00:00Z";
const newJobId = "50000000-0000-0000-0000-0000000000c1";
const existingJobId = "50000000-0000-0000-0000-0000000000c2";
const richPublicJobId = "50000000-0000-0000-0000-0000000000d1";
const legacyPublicJobId = "50000000-0000-0000-0000-0000000000d2";

const provinces: MockProvince[] = [
  { code: "HA_NOI", name: "Hà Nội" },
  { code: "DA_NANG", name: "Đà Nẵng" },
];

const provinceName = (code: string) => provinces.find((p) => p.code === code)?.name ?? code;

const skills = [
  { id: "skill-java", code: "JAVA", name: "Java", group: "Backend", active: true },
  { id: "skill-sql", code: "SQL", name: "SQL", group: "Database", active: true },
];

/** Đợi CKEditor dựng xong vùng soạn theo tên truy cập (lần đầu dev server biên dịch CKEditor khá lâu). */
async function waitForEditor(page: Page, name: string): Promise<Locator> {
  const editor = page.getByRole("textbox", { name });
  await expect(editor).toBeVisible({ timeout: 60_000 });
  await expect(editor).toHaveAttribute("contenteditable", "true");
  return editor;
}

/** Dựng đối tượng Job trả về từ body POST/PUT của form JD. */
function jobFromBody(id: string, body: Record<string, unknown>, status: JobStatus = "DRAFT"): MockJob {
  const codes = (body.provinceCodes as string[] | undefined) ?? [];
  return {
    id,
    companyId: "company-1",
    title: String(body.title ?? ""),
    position: (body.position as string | null) ?? null,
    level: (body.level as JobLevel | null) ?? null,
    type: (body.type as JobType | null) ?? null,
    quantity: (body.quantity as number | null) ?? null,
    city: codes.length ? codes.map(provinceName).join(", ") : null,
    address: null,
    branchId: null,
    branchName: null,
    provinces: codes.map((code) => ({ code, name: provinceName(code) })),
    workMode: (body.workMode as WorkMode | null) ?? null,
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
    skills: (body.skills as JobSkill[]) ?? [],
  };
}

function baseJob(overrides: Partial<MockJob> = {}): MockJob {
  return { ...jobFromBody(existingJobId, { title: "Java Backend Developer" }), ...overrides };
}

/** Giả lập phiên đăng nhập HR và các API /api/v1/** cho form JD và hồ sơ công ty. */
async function hrFixture(
  page: Page,
  options: { jobs?: MockJob[]; companyDescription?: string | null } = {},
) {
  const user = {
    id: "hr-workspace",
    role: "HR" as const,
    fullName: "Nguyễn Hoàng Minh Anh",
    companyId: "company-1",
    mustChangePassword: false,
    email: "hr@example.test",
  };

  let company: {
    id: string;
    name: string;
    taxCode: string;
    logoUrl: string | null;
    status: "ACTIVE";
    industry: string | null;
    city: string | null;
    website: string | null;
    size: string | null;
    description: string | null;
    address: string | null;
    createdAt: string;
    updatedAt: string;
  } = {
    id: "company-1",
    name: "Rikkei Technology",
    taxCode: "0101234567",
    logoUrl: null,
    status: "ACTIVE" as const,
    industry: "Công nghệ thông tin",
    city: "Hà Nội",
    website: "https://example.test",
    size: "201-1000",
    description:
      options.companyDescription !== undefined
        ? options.companyDescription
        : "Phát triển sản phẩm công nghệ và kết nối nhân tài.",
    address: "Hà Nội",
    createdAt: ts,
    updatedAt: ts,
  };

  const state = {
    jobs: new Map<string, MockJob>((options.jobs ?? []).map((j) => [j.id, j])),
    jobPostBodies: [] as Record<string, unknown>[],
    jobPutRequests: [] as { id: string; body: Record<string, unknown> }[],
    submitIds: [] as string[],
    companyPutBodies: [] as Record<string, unknown>[],
  };

  await page.addInitScript(
    (u) =>
      localStorage.setItem(
        "rikkei-jobs-auth",
        JSON.stringify({ state: { token: "test-token", user: u }, version: 0 }),
      ),
    user,
  );

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const method = request.method();
    if (method === "OPTIONS") return route.fulfill({ status: 204, headers: cors });

    const path = new URL(request.url()).pathname;
    const json = (data: unknown, status = 200) => route.fulfill({ status, headers: cors, json: data });

    if (method === "GET" && path.endsWith("/auth/me")) return json(user);
    if (method === "GET" && path.endsWith("/skills")) return json(skills);
    if (method === "GET" && path.endsWith("/companies/provinces")) return json(provinces);
    if (method === "GET" && path.endsWith("/companies/me/jobs")) {
      return json({ items: [], total: 0, page: 1, size: 100 });
    }
    if (path.endsWith("/companies/me")) {
      if (method === "GET") return json(company);
      if (method === "PUT") {
        const body = request.postDataJSON() as Record<string, unknown>;
        state.companyPutBodies.push(body);
        company = {
          ...company,
          name: String(body.name ?? company.name),
          industry: (body.industry as string | null) ?? null,
          size: (body.size as string | null) ?? null,
          address: (body.address as string | null) ?? null,
          city: (body.city as string | null) ?? null,
          website: (body.website as string | null) ?? null,
          description: (body.description as string | null) ?? null,
          updatedAt: ts,
        };
        return json(company);
      }
    }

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
      state.jobPutRequests.push({ id: jobMatch[1], body });
      const current = state.jobs.get(jobMatch[1]);
      const saved = jobFromBody(jobMatch[1], body, current?.status ?? "DRAFT");
      state.jobs.set(saved.id, saved);
      return json(saved);
    }
    if (path.endsWith("/jobs") && method === "POST") {
      const body = request.postDataJSON() as Record<string, unknown>;
      state.jobPostBodies.push(body);
      const saved = jobFromBody(newJobId, body);
      state.jobs.set(saved.id, saved);
      return json(saved);
    }

    return json({});
  });

  return state;
}

/** Giả lập các API công khai cho trang chi tiết JD (/jobs/{id}). */
async function publicJobFixture(page: Page, jobs: MockPublicJob[]) {
  const byId = new Map(jobs.map((j) => [j.id, j]));

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });

    const path = new URL(request.url()).pathname;
    const json = (data: unknown, status = 200) => route.fulfill({ status, headers: cors, json: data });

    if (path.endsWith("/skills")) return json(skills);

    const detailMatch = path.match(/\/public\/jobs\/([^/]+)$/);
    if (detailMatch) {
      const job = byId.get(decodeURIComponent(detailMatch[1]));
      return job ? json(job) : json({ code: "NOT_FOUND", message: "Không tìm thấy việc làm." }, 404);
    }

    if (path.endsWith("/public/jobs")) {
      return json({ items: [], total: 0, page: 1, size: 5 });
    }

    return json({});
  });
}

function publicJob(overrides: Partial<MockPublicJob> & Pick<MockPublicJob, "id" | "title">): MockPublicJob {
  return {
    position: "Backend Developer",
    level: "MIDDLE",
    type: "FULLTIME",
    quantity: 2,
    city: "Hà Nội",
    address: "Nam Từ Liêm, Hà Nội",
    workMode: "HYBRID",
    salaryMin: 20_000_000,
    salaryMax: 30_000_000,
    description: null,
    requirements: null,
    benefits: null,
    deadline: "2099-12-31",
    createdAt: ts,
    skills: [{ skillId: "skill-java", required: true, minScore: 70 }],
    company: {
      id: "company-1",
      name: "Rikkei Technology",
      logoUrl: null,
      industry: "Công nghệ thông tin",
      size: "201-1000",
      city: "Hà Nội",
    },
    ...overrides,
  };
}

test.describe("UI-02 soạn và xem rich text cho JD và công ty", () => {
  test.describe.configure({ timeout: 120_000 });

  test("HR soạn mô tả có in đậm và danh sách", async ({ page }) => {
    const state = await hrFixture(page);
    await page.goto("/hr/jobs/new");

    await page.locator("#job-title").fill("Backend Developer");
    const editor = await waitForEditor(page, "Mô tả công việc");

    await editor.click();
    await page.keyboard.type("Phát triển ");
    await page.keyboard.press("Control+B");
    await page.keyboard.type("dịch vụ lõi");
    await page.keyboard.press("Control+B");
    await page.keyboard.press("Enter");
    await page
      .locator("#job-description")
      .getByRole("button", { name: /Bulleted List|Danh sách/ })
      .first()
      .click();
    await page.keyboard.type("Thiết kế REST API");

    await page.getByRole("button", { name: "Lưu nháp", exact: true }).click();

    await expect.poll(() => state.jobPostBodies.length).toBe(1);
    const body = state.jobPostBodies[0];
    expect(String(body.description)).toContain("<strong>");
    expect(String(body.description)).toMatch(/<li[ >]/);
    expect(body.requirements).toBeNull();
  });

  test("mô tả chỉ có khoảng trắng bị báo thiếu khi gửi duyệt", async ({ page }) => {
    // Đủ các trường bắt buộc khác để chỉ riêng "Mô tả công việc" quyết định lỗi gửi duyệt.
    const draft = baseJob({
      position: "Backend Developer",
      level: "JUNIOR",
      type: "FULLTIME",
      quantity: 2,
      city: "Hà Nội",
      provinces: [provinces[0]],
      workMode: "ONSITE",
      deadline: "2099-12-31",
      description: null,
      skills: [{ skillId: "skill-java", required: true, minScore: 70 }],
    });
    const state = await hrFixture(page, { jobs: [draft] });
    await page.goto(`/hr/jobs/${existingJobId}`);

    const editor = await waitForEditor(page, "Mô tả công việc");

    // Gõ rồi xoá hết -> báo lỗi "Không được để trống" ở "Mô tả công việc".
    await editor.click();
    await page.keyboard.type("Nội dung tạm");
    await expect(editor).toContainText("Nội dung tạm");
    await page.keyboard.press("Control+A");
    await page.keyboard.press("Backspace");

    await page.getByRole("button", { name: "Tiếp: Kỹ năng →" }).click();
    await page.getByRole("button", { name: "Gửi duyệt", exact: true }).click();

    await expect(page.locator("#job-description-error")).toHaveText("Không được để trống");
    await expect(editor).toHaveAttribute("aria-invalid", "true");
    expect(state.jobPutRequests).toHaveLength(0);
    expect(state.submitIds).toHaveLength(0);

    // Gõ toàn khoảng trắng -> vẫn bị coi là trống khi gửi duyệt.
    await editor.click();
    await page.keyboard.type("   ");

    await page.getByRole("button", { name: "Tiếp: Kỹ năng →" }).click();
    await page.getByRole("button", { name: "Gửi duyệt", exact: true }).click();

    await expect(page.locator("#job-description-error")).toHaveText("Không được để trống");
    expect(state.jobPutRequests).toHaveLength(0);
    expect(state.submitIds).toHaveLength(0);
  });

  test("JD cũ văn bản thuần mở vào editor không dirty", async ({ page }) => {
    const legacy = baseJob({ description: "Dòng 1\n\nDòng 2" });
    await hrFixture(page, { jobs: [legacy] });
    await page.goto(`/hr/jobs/${existingJobId}`);

    const editor = await waitForEditor(page, "Mô tả công việc");
    await expect(editor.locator("p")).toHaveCount(2);
    await expect(editor.locator("p").nth(0)).toHaveText("Dòng 1");
    await expect(editor.locator("p").nth(1)).toHaveText("Dòng 2");

    // Chưa gõ gì thì chỉ báo dirty của form không bật.
    await expect(page.getByText("Có thay đổi chưa lưu")).toHaveCount(0);
  });

  test("vượt giới hạn hiện lỗi", async ({ page }) => {
    const state = await hrFixture(page);
    await page.goto("/hr/jobs/new");

    await page.locator("#job-title").fill("Backend Developer");
    const editor = await waitForEditor(page, "Mô tả công việc");

    await editor.click();
    await page.keyboard.insertText("a".repeat(5001));
    await expect(page.getByText("5001/5000")).toBeVisible();

    await page.getByRole("button", { name: "Lưu nháp", exact: true }).click();

    await expect(page.locator("#job-description-error")).toHaveText("Tối đa 5000 ký tự");
    await expect(editor).toHaveAttribute("aria-invalid", "true");
    expect(state.jobPostBodies).toHaveLength(0);
  });

  test("trang chi tiết JD hiển thị rich text và lọc script", async ({ page }) => {
    await publicJobFixture(page, [
      publicJob({
        id: richPublicJobId,
        title: "Kỹ sư Backend Java",
        description: "<p>An toàn</p><ul><li>Một</li></ul><script>window.__xss=1</script>",
      }),
      publicJob({
        id: legacyPublicJobId,
        title: "Kỹ sư Hệ thống cũ",
        description: "- Phát triển dịch vụ backend\n- Viết kiểm thử tự động",
      }),
    ]);

    await page.goto(`/jobs/${richPublicJobId}`);
    await expect(page.getByRole("heading", { level: 1, name: "Kỹ sư Backend Java" })).toBeVisible();

    const richDesc = page
      .locator("section")
      .filter({ has: page.getByRole("heading", { level: 2, name: "Mô tả công việc", exact: true }) });
    await expect(richDesc.locator("p", { hasText: "An toàn" })).toBeVisible();
    await expect(richDesc.locator("li")).toHaveCount(1);
    await expect(richDesc.locator("li")).toHaveText("Một");
    await expect(richDesc.locator("script")).toHaveCount(0);
    expect(await page.evaluate(() => (window as unknown as { __xss?: number }).__xss)).toBeUndefined();

    // JD văn bản thuần cũ có các dòng bắt đầu bằng "-" vẫn được dựng thành danh sách.
    await page.goto(`/jobs/${legacyPublicJobId}`);
    await expect(page.getByRole("heading", { level: 1, name: "Kỹ sư Hệ thống cũ" })).toBeVisible();

    const legacyDesc = page
      .locator("section")
      .filter({ has: page.getByRole("heading", { level: 2, name: "Mô tả công việc", exact: true }) });
    await expect(legacyDesc.locator("ul > li")).toHaveCount(2);
    await expect(legacyDesc.locator("ul > li").nth(0)).toHaveText("Phát triển dịch vụ backend");
    await expect(legacyDesc.locator("ul > li").nth(1)).toHaveText("Viết kiểm thử tự động");
  });

  test("sửa giới thiệu công ty", async ({ page }) => {
    const state = await hrFixture(page, { companyDescription: "" });
    await page.goto("/hr/company");

    await page.getByRole("tab", { name: "Giới thiệu", exact: true }).click();
    const editor = await waitForEditor(page, "Giới thiệu");

    await editor.click();
    await page.keyboard.press("Control+I");
    await page.keyboard.type("Môi trường kỹ thuật sáng tạo");

    await page.getByRole("button", { name: "Lưu thay đổi", exact: true }).click();

    await expect.poll(() => state.companyPutBodies.length).toBe(1);
    expect(String(state.companyPutBodies[0].description)).toContain("<em>");
    expect(String(state.companyPutBodies[0].description)).toContain("Môi trường kỹ thuật sáng tạo");
  });
});
