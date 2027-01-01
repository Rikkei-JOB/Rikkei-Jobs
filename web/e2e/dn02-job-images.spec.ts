import { test, expect, type Page, type Request, type Route } from "@playwright/test";
import type { Job, JobSkill, JobStatus } from "../src/interface/job";
import type { StaffJobDetail } from "../src/interface/staff-job";
import { GALLERY_TRANSFORM, THUMB_TRANSFORM, cloudinaryVariant } from "../src/schemas/image.schema";

const A = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a.png";
const B = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/b.png";
const pngBuffer = Buffer.from(
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aXmUAAAAASUVORK5CYII=",
  "base64",
);

const SIGN = {
  cloudName: "demo",
  apiKey: "123456",
  timestamp: 1798761600,
  signature: "sig",
  folder: "rikkei-jobs/intro",
  allowedFormats: "jpg,png",
};

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
};

const ts = "2026-11-25T02:00:00Z";
const newJobId = "50000000-0000-0000-0000-0000000000e1";
const existingJobId = "50000000-0000-0000-0000-0000000000e2";
const imageError = "Ảnh phải được tải lên qua chức năng thêm ảnh của hệ thống";

const provinces = [{ code: "HA_NOI", name: "Hà Nội" }];
const skills = [{ id: "skill-java", code: "JAVA", name: "Java", group: "Backend", active: true }];

/** Phục vụ ảnh tĩnh trên CDN Cloudinary để trình duyệt tải thành công. */
async function serveCdn(page: Page) {
  await page.route("https://res.cloudinary.com/**", (route) =>
    route.fulfill({ status: 200, headers: { ...cors, "Content-Type": "image/png" }, body: pngBuffer }),
  );
}

/** Dựng Job trả về từ body POST/PUT của form JD; giữ nguyên `images` để form nạp lại đúng ảnh. */
function jobFromBody(id: string, body: Record<string, unknown>, status: JobStatus = "DRAFT"): Job {
  const codes = (body.provinceCodes as string[] | undefined) ?? [];
  const selected = provinces.filter((province) => codes.includes(province.code));
  return {
    id,
    companyId: "company-1",
    title: String(body.title ?? ""),
    position: (body.position as Job["position"]) ?? null,
    level: (body.level as Job["level"]) ?? null,
    type: (body.type as Job["type"]) ?? null,
    quantity: (body.quantity as number | null) ?? null,
    city: selected.length ? selected.map((province) => province.name).join(", ") : null,
    address: null,
    branchId: null,
    branchName: null,
    provinces: selected,
    workMode: (body.workMode as Job["workMode"]) ?? null,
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
    skills: (body.skills as JobSkill[] | undefined) ?? [],
    images: body.images as string[] | undefined,
  } as Job;
}

/** JD nháp đã đủ trường để gửi duyệt. */
function draftJob(overrides: Partial<Job> = {}): Job {
  return {
    ...jobFromBody(existingJobId, {
      title: "Java Backend Developer",
      position: "Backend Developer",
      level: "JUNIOR",
      type: "FULLTIME",
      quantity: 2,
      provinceCodes: ["HA_NOI"],
      workMode: "ONSITE",
      deadline: "2099-12-31",
      description: "<p>Phát triển dịch vụ</p>",
      skills: [{ skillId: "skill-java", required: true, minScore: 70 }],
      images: [],
    }),
    ...overrides,
  };
}

interface SetupOptions {
  job?: Job;
  /** Thay phản hồi mặc định của Cloudinary (ví dụ để giữ request lại). */
  cloudinary?: (route: Route) => Promise<void>;
  /** Thay phản hồi mặc định của PUT /jobs/{id}. */
  putError?: { status: number; body: unknown };
}

/** Giả lập phiên HR, toàn bộ API /api/v1/** của form JD và các endpoint Cloudinary. */
async function setup(page: Page, { job, cloudinary, putError }: SetupOptions = {}) {
  const user = {
    id: "hr-user",
    role: "HR" as const,
    fullName: "HR A",
    email: "hr@example.test",
    companyId: "company-1",
    mustChangePassword: false,
  };

  await page.addInitScript(
    (u) => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user: u }, version: 0 })),
    user,
  );

  const state = {
    job,
    posts: [] as Record<string, unknown>[],
    puts: [] as Record<string, unknown>[],
    cloudinaryRequests: [] as Request[],
  };

  await serveCdn(page);

  const uploadQueue = [A, B];
  await page.route("https://api.cloudinary.com/v1_1/demo/image/upload", async (route) => {
    const request = route.request();
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    state.cloudinaryRequests.push(request);
    if (cloudinary) return cloudinary(route);
    const secureUrl = uploadQueue[state.cloudinaryRequests.length - 1] ?? A;
    return route.fulfill({ status: 200, headers: cors, json: { secure_url: secureUrl } });
  });

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const method = request.method();
    if (method === "OPTIONS") return route.fulfill({ status: 204, headers: cors });

    const path = new URL(request.url()).pathname;
    const json = (data: unknown, status = 200) => route.fulfill({ status, headers: cors, json: data });

    if (method === "GET" && path.endsWith("/auth/me")) return json(user);
    if (method === "GET" && path.endsWith("/skills")) return json(skills);
    if (method === "GET" && path.endsWith("/companies/provinces")) return json(provinces);
    if (method === "POST" && path.endsWith("/companies/images/sign")) return json(SIGN);
    if (method === "GET" && path.endsWith("/companies/me/jobs")) {
      return json({ items: [], total: 0, page: 1, size: 100 });
    }
    if (method === "GET" && path.endsWith("/companies/me")) {
      return json({
        id: "company-1",
        name: "Rikkei Technology",
        taxCode: "0101234567",
        logoUrl: null,
        status: "ACTIVE",
        createdAt: ts,
        updatedAt: ts,
      });
    }

    const jobMatch = path.match(/\/jobs\/([^/]+)$/);
    if (jobMatch && method === "GET") {
      return state.job?.id === jobMatch[1]
        ? json(state.job)
        : json({ code: "NOT_FOUND", message: "Không tìm thấy JD" }, 404);
    }
    if (jobMatch && method === "PUT") {
      const body = request.postDataJSON() as Record<string, unknown>;
      state.puts.push(body);
      if (putError) return json(putError.body, putError.status);
      state.job = jobFromBody(jobMatch[1], body, state.job?.status ?? "DRAFT");
      return json(state.job);
    }
    if (method === "POST" && path.endsWith("/jobs")) {
      const body = request.postDataJSON() as Record<string, unknown>;
      state.posts.push(body);
      state.job = jobFromBody(newJobId, body);
      return json(state.job);
    }

    return json({});
  });

  return state;
}

/** Tin công khai tối thiểu; `extra` thêm coverImage/images khi cần (mặc định không có hai trường này). */
function publicJob(index: number, extra: { coverImage?: string | null; images?: string[] } = {}) {
  return {
    id: `10000000-0000-0000-0000-00000000000${index}`,
    title: `Tin tuyển dụng số ${index}`,
    position: "Backend Developer",
    level: "MIDDLE",
    type: "FULLTIME",
    quantity: 2,
    city: "Hà Nội",
    address: "Nam Từ Liêm, Hà Nội",
    workMode: "HYBRID",
    salaryMin: 20_000_000,
    salaryMax: 30_000_000,
    description: "<p>Mô tả tin</p>",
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
    ...extra,
  };
}

/** Giả lập các API công khai cho trang việc làm (/jobs) và trang JD (/jobs/{id}). */
async function setupPublic(page: Page, jobs: ReturnType<typeof publicJob>[]) {
  await serveCdn(page);
  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });

    const path = new URL(request.url()).pathname;
    const json = (data: unknown, status = 200) => route.fulfill({ status, headers: cors, json: data });

    if (path.endsWith("/skills")) return json(skills);

    const detail = path.match(/\/public\/jobs\/([^/]+)$/);
    if (detail) {
      const job = jobs.find((item) => item.id === detail[1]);
      return job ? json(job) : json({ code: "NOT_FOUND", message: "Không tìm thấy việc làm." }, 404);
    }
    if (path.endsWith("/public/jobs")) return json({ items: jobs, total: jobs.length, page: 1, size: 20 });

    return json({});
  });
}

/** Giả lập phiên STAFF và GET /staff/jobs/{id} cho màn duyệt JD. */
async function setupStaffReview(page: Page, job: Job) {
  const user = {
    id: "staff-user",
    role: "STAFF" as const,
    fullName: "Cán bộ A",
    email: "staff@example.test",
    companyId: null,
    mustChangePassword: false,
  };
  await page.addInitScript(
    (u) => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user: u }, version: 0 })),
    user,
  );

  const detail: StaffJobDetail = {
    job,
    reviewedBy: null,
    company: {
      id: "company-1",
      name: "Rikkei Technology",
      status: "ACTIVE",
      industry: null,
      size: null,
      city: null,
      logoUrl: null,
    },
  };

  await serveCdn(page);
  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });

    const path = new URL(request.url()).pathname;
    const json = (data: unknown) => route.fulfill({ status: 200, headers: cors, json: data });

    if (path.endsWith("/auth/me")) return json(user);
    if (path.endsWith("/skills")) return json(skills);
    if (path.endsWith(`/staff/jobs/${job.id}`)) return json(detail);
    return json({});
  });
}

const addImageButton = (page: Page) => page.locator("main button", { hasText: "Thêm ảnh" });
const saveButton = (page: Page) => page.getByRole("button", { name: "Lưu nháp", exact: true });
const formImage = (page: Page, position: number) => page.locator(`img[alt="Ảnh của JD ${position}"]`);
const png = (name: string) => ({ name, mimeType: "image/png", buffer: pngBuffer });

test.describe("DN-02 ảnh của JD", () => {
  // Lần đầu dev server biên dịch form JD (có CKEditor) khá lâu.
  test.describe.configure({ timeout: 120_000 });

  test.describe("khi có khung xem trước", () => {
    test.use({ viewport: { width: 1440, height: 900 } });

    test("taoJD_taiHaiAnh_doiThuTu_luuDungThuTu", async ({ page }) => {
      const state = await setup(page);
      await page.goto("/hr/jobs/new");

      await page.locator("#job-title").fill("Backend Developer");
      await expect(addImageButton(page)).toBeEnabled();
      await page.getByTestId("job-images-input").setInputFiles([png("first.png"), png("second.png")]);
      await expect(formImage(page, 1)).toHaveAttribute("src", A);
      await expect(formImage(page, 2)).toHaveAttribute("src", B);

      await page.getByRole("button", { name: "Đưa ảnh 2 sang trái" }).click();
      await expect(formImage(page, 1)).toHaveAttribute("src", B);
      await expect(page.locator("li[data-image-tile]").first()).toContainText("Ảnh đại diện");

      const preview = page.getByRole("complementary", { name: "Xem trước như ứng viên" });
      await expect(preview.locator(`img[src="${cloudinaryVariant(B, THUMB_TRANSFORM)}"]`)).toBeVisible();
      await expect(preview.getByText("Trang JD có 2 ảnh")).toBeVisible();

      await saveButton(page).click();
      await expect.poll(() => state.posts.length).toBe(1);
      expect(state.posts[0].images).toEqual([B, A]);

      expect(state.cloudinaryRequests).toHaveLength(2);
      for (const request of state.cloudinaryRequests) {
        expect(request.headers()["authorization"]).toBeUndefined();
      }
    });
  });

  test("suaJD_khongDoiAnh_guiLaiMangCu", async ({ page }) => {
    const state = await setup(page, { job: draftJob({ images: [A, B] }) });
    await page.goto(`/hr/jobs/${existingJobId}`);

    await expect(formImage(page, 2)).toHaveAttribute("src", B);
    await page.locator("#job-title").fill("Senior Java Developer");
    await saveButton(page).click();

    await expect.poll(() => state.puts.length).toBe(1);
    expect(state.puts[0].title).toBe("Senior Java Developer");
    expect(state.puts[0].images).toEqual([A, B]);
  });

  test("suaJD_xoaAnh_guiMangRong", async ({ page }) => {
    const state = await setup(page, { job: draftJob({ images: [A] }) });
    await page.goto(`/hr/jobs/${existingJobId}`);

    await page.getByRole("button", { name: "Xoá ảnh 1" }).click();
    await expect(formImage(page, 1)).toHaveCount(0);
    await saveButton(page).click();

    await expect.poll(() => state.puts.length).toBe(1);
    expect(state.puts[0].images).toEqual([]);
  });

  test("jdCu_khongCoImages_moVaLuuDuoc", async ({ page }) => {
    const errors: Error[] = [];
    page.on("pageerror", (error) => errors.push(error));
    const legacy = draftJob();
    delete legacy.images;
    const state = await setup(page, { job: legacy });
    await page.goto(`/hr/jobs/${existingJobId}`);

    await expect(addImageButton(page)).toBeVisible();
    await page.locator("#job-title").fill("Senior Java Developer");
    await saveButton(page).click();

    await expect.poll(() => state.puts.length).toBe(1);
    expect(state.puts[0].images).toEqual([]);
    expect(errors).toEqual([]);
  });

  test("dangTaiAnh_khoaLuuVaGuiDuyet", async ({ page }) => {
    let releaseUpload!: () => void;
    const gate = new Promise<void>((resolve) => {
      releaseUpload = resolve;
    });
    const state = await setup(page, {
      job: draftJob(),
      cloudinary: async (route) => {
        await gate;
        await route.fulfill({ status: 200, headers: cors, json: { secure_url: A } });
      },
    });
    await page.goto(`/hr/jobs/${existingJobId}`);

    await expect(addImageButton(page)).toBeEnabled();
    await page.getByTestId("job-images-input").setInputFiles(png("a.png"));
    await expect.poll(() => state.cloudinaryRequests.length).toBe(1);

    // Ở bước 2, ô ảnh đang ẩn nhưng vẫn đang tải: các nút hành động phải khoá.
    await page.getByRole("button", { name: "Tiếp: Kỹ năng →" }).click();
    const submitButton = page.getByRole("button", { name: "Gửi duyệt", exact: true });
    await expect(saveButton(page)).toBeDisabled();
    await expect(submitButton).toBeDisabled();
    await expect(page.getByText(/Đang tải ảnh lên/)).toBeVisible();

    releaseUpload();
    await expect(saveButton(page)).toBeEnabled();
    await expect(submitButton).toBeEnabled();

    await saveButton(page).click();
    await expect.poll(() => state.puts.length).toBe(1);
    expect(state.puts[0].images).toEqual([A]);
  });

  test("loiAnhTuBackend_veBuoc1_hienDuoiO", async ({ page }) => {
    const state = await setup(page, {
      job: draftJob({ images: [A] }),
      putError: {
        status: 400,
        body: { code: "VALIDATION_ERROR", message: "Dữ liệu không hợp lệ", errors: { images: imageError } },
      },
    });
    await page.goto(`/hr/jobs/${existingJobId}`);

    await expect(formImage(page, 1)).toBeVisible();
    await page.getByRole("button", { name: "Tiếp: Kỹ năng →" }).click();
    await saveButton(page).click();

    await expect.poll(() => state.puts.length).toBe(1);
    const firstStep = page.getByRole("button", { name: /1\. Thông tin chung/ });
    await expect(firstStep).toHaveAttribute("aria-current", "step");
    await expect(firstStep).toContainText("!");
    await expect(page.locator("#job-images-error")).toContainText(imageError);
    await expect(addImageButton(page)).toBeFocused();
  });

  test("jdChoDuyet_oAnhChiDoc", async ({ page }) => {
    await setup(page, { job: draftJob({ status: "PENDING", images: [A] }) });
    await page.goto(`/hr/jobs/${existingJobId}`);

    await expect(formImage(page, 1)).toHaveAttribute("src", A);
    await expect(formImage(page, 1)).toBeVisible();
    await expect(page.getByRole("button", { name: "Xoá ảnh 1" })).toBeDisabled();
    await expect(addImageButton(page)).toBeDisabled();
  });

  test("trangViecLam_theCoAnhDaiDien_anhLoiBiAn", async ({ page }) => {
    await setupPublic(page, [
      publicJob(1, { coverImage: A }),
      publicJob(2, { coverImage: null }),
      publicJob(3, { coverImage: B }),
    ]);
    // Đăng ký sau route CDN chung nên được ưu tiên.
    let brokenRequests = 0;
    await page.route("**/b.png", (route) => {
      brokenRequests += 1;
      return route.fulfill({ status: 404, headers: cors, body: "" });
    });

    await page.goto("/jobs");
    const cards = page.locator("article.jb-card");
    await expect(cards).toHaveCount(3);
    const covers = (index: number) => cards.nth(index).locator('img[src^="https://res.cloudinary.com"]');

    await expect(covers(0)).toHaveAttribute("src", cloudinaryVariant(A, THUMB_TRANSFORM));
    await expect(covers(1)).toHaveCount(0);
    // Chắc chắn ảnh lỗi đã thực sự được tải rồi mới bị ẩn.
    await expect.poll(() => brokenRequests).toBeGreaterThan(0);
    await expect(covers(2)).toHaveCount(0);

    for (const index of [0, 1, 2]) {
      await expect(cards.nth(index).getByRole("link", { name: `Tin tuyển dụng số ${index + 1}` })).toBeVisible();
    }
  });

  test("trangJD_hienAnhDungThuTu", async ({ page }) => {
    const job = publicJob(1, { coverImage: B, images: [B, A] });
    await setupPublic(page, [job]);
    await page.goto(`/jobs/${job.id}`);

    await expect(page.getByRole("heading", { name: "Hình ảnh", exact: true })).toBeVisible();
    await expect(page.locator('img[alt="Ảnh của JD 1"]')).toHaveAttribute("src", cloudinaryVariant(B, GALLERY_TRANSFORM));
    await expect(page.locator('img[alt="Ảnh của JD 2"]')).toHaveAttribute("src", cloudinaryVariant(A, GALLERY_TRANSFORM));
  });

  test("trangJD_khongCoImages_khongHienKhoi", async ({ page }) => {
    const errors: Error[] = [];
    page.on("pageerror", (error) => errors.push(error));
    const jobs = [publicJob(1), publicJob(2)];
    await setupPublic(page, jobs);

    await page.goto(`/jobs/${jobs[0].id}`);
    await expect(page.getByRole("heading", { level: 1, name: jobs[0].title })).toBeVisible();
    await expect(page.getByRole("heading", { name: "Mô tả công việc" })).toBeVisible();
    await expect(page.getByRole("heading", { name: "Hình ảnh", exact: true })).toHaveCount(0);

    await page.goto("/jobs");
    await expect(page.locator("article.jb-card")).toHaveCount(2);
    await expect(page.getByRole("heading", { name: "Hình ảnh", exact: true })).toHaveCount(0);
    await expect(page.locator('img[src^="https://res.cloudinary.com"]')).toHaveCount(0);
    expect(errors).toEqual([]);
  });

  test("staffDuyetJD_thayAnhCuaJD", async ({ page }) => {
    await setupStaffReview(page, draftJob({ status: "PENDING", images: [B, A] }));
    await page.goto(`/staff/jobs/${existingJobId}`);

    await expect(page.getByRole("heading", { name: /^Hình ảnh/ })).toBeVisible();
    await expect(page.locator('img[alt="Ảnh của JD 1"]')).toHaveAttribute("src", cloudinaryVariant(B, GALLERY_TRANSFORM));
  });

  test("staffDuyetJD_khongCoImages_khongHienKhoi", async ({ page }) => {
    const errors: Error[] = [];
    page.on("pageerror", (error) => errors.push(error));
    const legacy = draftJob({ status: "PENDING" });
    delete legacy.images;
    await setupStaffReview(page, legacy);
    await page.goto(`/staff/jobs/${existingJobId}`);

    await expect(page.getByRole("heading", { name: "Mô tả công việc" })).toBeVisible();
    await expect(page.getByRole("heading", { name: /^Hình ảnh/ })).toHaveCount(0);
    expect(errors).toEqual([]);
  });
});
