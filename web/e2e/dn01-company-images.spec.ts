import { test, expect, type Page, type Request, type Route } from "@playwright/test";
import { GALLERY_TRANSFORM, cloudinaryVariant } from "../src/schemas/image.schema";

const companyId = "40000000-0000-0000-0000-000000000003";
const createdAt = "2026-11-25T02:00:00Z";
const updatedAt = "2026-11-25T02:00:00Z";
const pngBase64 =
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aXmUAAAAASUVORK5CYII=";
const pngBuffer = Buffer.from(pngBase64, "base64");

const A = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a.png";
const B = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/b.png";
const SEVEN_IMAGES = Array.from(
  { length: 7 },
  (_, index) => `https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/p${index + 1}.png`,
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
  "Access-Control-Allow-Methods": "GET,POST,PUT,DELETE,OPTIONS",
};

// Các đường dẫn danh sách phân trang trên /hr và /staff trả trang rỗng để trang không báo lỗi khi dựng.
const emptyPagePaths = [
  "/companies/me/jobs",
  "/recruitment/hr/applications",
  "/recruitment/companies/me/interviews",
  "/staff/jobs",
  "/staff/profile-reviews",
  "/recruitment/staff/applications",
  "/staff/companies",
  "/staff/sync-runs",
];

interface SetupOptions {
  role?: "HR" | "STAFF";
  /** undefined = fixture không có trường images (mô phỏng dữ liệu/fixture cũ). */
  images?: string[] | undefined;
  sign?: { status: number; body: unknown };
  cloudinary?: (route: Route) => Promise<void>;
}

interface SavedCompanyBody {
  name: string;
  images: string[];
  [key: string]: unknown;
}

// Tìm theo chữ hiển thị của nút "Thêm ảnh".
const addImageButton = (page: Page) => page.locator("main button", { hasText: "Thêm ảnh" });

/** Giả lập phiên đăng nhập, toàn bộ API /api/v1/** và các endpoint Cloudinary cho luồng ảnh giới thiệu công ty. */
async function setup(
  page: Page,
  { role = "HR", images = undefined, sign, cloudinary }: SetupOptions = {},
) {
  const user =
    role === "STAFF"
      ? {
          id: "staff-user",
          fullName: "Staff A",
          email: "staff@example.test",
          role: "STAFF" as const,
          companyId: null,
          mustChangePassword: false,
        }
      : {
          id: "hr-user",
          fullName: "HR A",
          email: "hr@example.test",
          role: "HR" as const,
          companyId,
          mustChangePassword: false,
        };

  await page.addInitScript(
    (u) =>
      localStorage.setItem(
        "rikkei-jobs-auth",
        JSON.stringify({ state: { token: "test-token", user: u }, version: 0 }),
      ),
    user,
  );

  const initialCompany: Record<string, unknown> = {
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
  };
  if (images !== undefined) {
    initialCompany.images = [...images];
  }

  const state = {
    company: initialCompany,
    puts: [] as SavedCompanyBody[],
    cloudinaryRequests: [] as Request[],
    calls: {
      sign: 0,
    },
  };

  // Phục vụ ảnh tĩnh trên CDN Cloudinary để trình duyệt tải thành công (test lỗi ảnh sẽ ghi đè riêng URL cần lỗi).
  await page.route("https://res.cloudinary.com/**", async (route) => {
    await route.fulfill({
      status: 200,
      headers: { ...cors, "Content-Type": "image/png" },
      body: pngBuffer,
    });
  });

  // Giả lập endpoint tải ảnh lên Cloudinary, trả lần lượt A, B, ...
  const uploadQueue = [
    A,
    B,
    ...Array.from(
      { length: 8 },
      (_, idx) => `https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/extra-${idx + 1}.png`,
    ),
  ];
  let uploadCursor = 0;

  await page.route("https://api.cloudinary.com/v1_1/demo/image/upload", async (route) => {
    const request = route.request();
    if (request.method() === "OPTIONS") {
      return route.fulfill({ status: 204, headers: cors });
    }
    state.cloudinaryRequests.push(request);
    if (cloudinary) {
      return cloudinary(route);
    }
    const secureUrl = uploadQueue[uploadCursor] ?? A;
    uploadCursor += 1;
    return route.fulfill({
      status: 200,
      headers: cors,
      json: { secure_url: secureUrl },
    });
  });

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const method = request.method();
    const pathname = new URL(request.url()).pathname;
    const json = (data: unknown, status = 200) =>
      route.fulfill({ status, headers: cors, json: data });

    if (method === "OPTIONS") {
      return route.fulfill({ status: 204, headers: cors });
    }

    if (pathname.includes("/companies/logos/")) {
      return route.fulfill({
        headers: { ...cors, "Content-Type": "image/png" },
        body: pngBuffer,
      });
    }

    if (method === "GET" && pathname.endsWith("/auth/me")) {
      return json(user);
    }

    if (method === "POST" && pathname.endsWith("/companies/images/sign")) {
      state.calls.sign += 1;
      return json(sign ? sign.body : SIGN, sign ? sign.status : 200);
    }

    if (method === "GET" && pathname.endsWith("/companies/me")) {
      return json(state.company);
    }

    if (method === "PUT" && pathname.endsWith("/companies/me")) {
      const body = request.postDataJSON() as SavedCompanyBody;
      state.puts.push(body);
      state.company = { ...state.company, ...body, updatedAt };
      return json(state.company);
    }

    if (method === "GET" && pathname.endsWith(`/public/companies/${companyId}`)) {
      const detail: Record<string, unknown> = {
        id: companyId,
        name: state.company.name,
        logoUrl: state.company.logoUrl,
        industry: state.company.industry,
        size: state.company.size,
        city: state.company.city,
        openJobs: 0,
        address: state.company.address,
        website: state.company.website,
        description: state.company.description,
      };
      if ("images" in state.company && state.company.images !== undefined) {
        detail.images = state.company.images;
      }
      return json(detail);
    }

    if (method === "GET" && pathname.endsWith("/public/companies")) {
      return json([
        {
          id: companyId,
          name: state.company.name,
          logoUrl: state.company.logoUrl,
          industry: state.company.industry,
          size: state.company.size,
          city: state.company.city,
          openJobs: 0,
        },
      ]);
    }

    if (method === "GET" && pathname.includes("/public/jobs")) {
      return json({ items: [], total: 0, page: 1, size: 20 });
    }

    if (method === "GET" && pathname.endsWith("/skills")) {
      return json([]);
    }

    if (
      method === "GET" &&
      (pathname.endsWith("/companies/me/jobs/summary") || pathname.endsWith("/staff/jobs/summary"))
    ) {
      return json({
        total: 0,
        byStatus: { DRAFT: 0, PENDING: 0, APPROVED: 0, REJECTED: 0, CLOSED: 0 },
        expiringSoon: 0,
      });
    }

    if (method === "GET" && pathname.endsWith("/companies/me/jobs/application-stats")) {
      return json({ items: [] });
    }

    if (method === "GET" && emptyPagePaths.some((suffix) => pathname.endsWith(suffix))) {
      return json({ items: [], total: 0, page: 1, size: 20 });
    }

    return json({});
  });

  return state;
}

test("taiHaiAnh_doiThuTu_xoa_luuDungThuTu", async ({ page }) => {
  const state = await setup(page);
  await page.goto("/hr/company");

  await expect(addImageButton(page)).toBeVisible();
  await page.getByTestId("images-input").setInputFiles([
    { name: "first.png", mimeType: "image/png", buffer: pngBuffer },
    { name: "second.png", mimeType: "image/png", buffer: pngBuffer },
  ]);

  // Chờ cả 2 ảnh tải xong và hiện nhãn Ảnh đại diện ở ô đầu.
  const uploadedImages = page.getByAltText(/^Ảnh giới thiệu công ty \d+$/);
  await expect(uploadedImages).toHaveCount(2);
  await expect(page.getByText("Ảnh đại diện", { exact: true })).toBeVisible();

  // Đổi ảnh thứ 2 lên vị trí đầu rồi lưu lần 1.
  await page.getByRole("button", { name: "Đưa ảnh 2 sang trái" }).click();
  await page.getByRole("button", { name: "Lưu thay đổi" }).click();
  await expect.poll(() => state.puts.length).toBe(1);
  await expect(page.getByText(/Đã lưu lúc/)).toBeVisible();
  expect(state.puts[0].images).toEqual([B, A]);

  // Xoá ảnh thứ 2 rồi lưu lần 2.
  await page.getByRole("button", { name: "Xoá ảnh 2" }).click();
  await expect(uploadedImages).toHaveCount(1);
  await page.getByRole("button", { name: "Lưu thay đổi" }).click();
  await expect.poll(() => state.puts.length).toBe(2);
  expect(state.puts[1].images).toEqual([B]);

  // Kiểm tra chữ ký chỉ gọi 1 lần và mọi request Cloudinary không mang Bearer token, đủ tham số ký.
  expect(state.calls.sign).toBe(1);
  expect(state.cloudinaryRequests).toHaveLength(2);
  for (const req of state.cloudinaryRequests) {
    expect(req.headers()["authorization"]).toBeUndefined();
    const body = req.postData() ?? "";
    expect(body).toContain("api_key");
    expect(body).toContain("signature");
    expect(body).toContain("folder");
    expect(body).toContain("allowed_formats");
    expect(body).toContain("timestamp");
  }
});

test("banPhim_giuFocusSauKhiDoiThuTuVaXoa", async ({ page }) => {
  await setup(page, { images: [A, B] });
  await page.goto("/hr/company");

  // Quy tắc: sau khi chuyển, focus nút cùng hướng của ảnh vừa chuyển; nếu nút đó bị khoá (ảnh tới mép)
  // thì focus nút hướng ngược lại. Ảnh A sang ô 2 nên "sang phải" bị khoá.
  const moveRight = page.getByRole("button", { name: "Đưa ảnh 1 sang phải" });
  await moveRight.focus();
  await page.keyboard.press("Enter");
  await expect(page.getByRole("button", { name: "Đưa ảnh 2 sang trái" })).toBeFocused();

  // Sau khi xoá, focus nút Xoá của ảnh vừa dồn vào cùng vị trí.
  const removeFirst = page.getByRole("button", { name: "Xoá ảnh 1" });
  await removeFirst.focus();
  await page.keyboard.press("Enter");
  await expect(page.getByAltText(/^Ảnh giới thiệu công ty \d+$/)).toHaveCount(1);
  await expect(removeFirst).toBeFocused();
});

test("fileSaiDinhDang_khongGoiKy", async ({ page }) => {
  const state = await setup(page);
  await page.goto("/hr/company");

  await expect(addImageButton(page)).toBeVisible();
  await page.getByTestId("images-input").setInputFiles({
    name: "a.gif",
    mimeType: "image/gif",
    buffer: Buffer.from("GIF89a"),
  });

  // Lọc trong main vì Next.js luôn gắn thêm #__next-route-announcer__ có role="alert" ở gốc trang.
  await expect(page.locator("main").getByRole("alert")).toContainText("Chỉ chấp nhận ảnh JPG hoặc PNG");
  expect(state.calls.sign).toBe(0);
});

test("dangTaiAnh_khoaNutLuu", async ({ page }) => {
  let releaseUpload!: () => void;
  const uploadGate = new Promise<void>((resolve) => {
    releaseUpload = resolve;
  });

  const state = await setup(page, {
    cloudinary: async (route) => {
      await uploadGate;
      await route.fulfill({
        status: 200,
        headers: cors,
        json: { secure_url: A },
      });
    },
  });
  await page.goto("/hr/company");

  const saveButton = page.getByRole("button", { name: "Lưu thay đổi" });
  await expect(saveButton).toBeEnabled();

  await page.getByTestId("images-input").setInputFiles({
    name: "a.png",
    mimeType: "image/png",
    buffer: pngBuffer,
  });

  // Trong lúc Cloudinary chưa trả về: nút Lưu bị khoá và có thông báo đang tải ảnh.
  await expect.poll(() => state.cloudinaryRequests.length).toBe(1);
  await expect(saveButton).toBeDisabled();
  await expect(page.getByText(/Đang tải ảnh lên/)).toBeVisible();

  // Nhả request Cloudinary: nút Lưu mở lại và lưu được mảng ảnh mới.
  releaseUpload();
  await expect(page.getByAltText("Ảnh giới thiệu công ty 1")).toBeVisible();
  await expect(saveButton).toBeEnabled();

  await saveButton.click();
  await expect.poll(() => state.puts.length).toBe(1);
  expect(state.puts[0].images).toEqual([A]);
});

test("chonVuotSoCho_chiTaiPhanConCho", async ({ page }) => {
  const state = await setup(page, { images: SEVEN_IMAGES });
  await page.goto("/hr/company");

  const uploadedImages = page.getByAltText(/^Ảnh giới thiệu công ty \d+$/);
  await expect(uploadedImages).toHaveCount(7);

  await page.getByTestId("images-input").setInputFiles([
    { name: "extra-1.png", mimeType: "image/png", buffer: pngBuffer },
    { name: "extra-2.png", mimeType: "image/png", buffer: pngBuffer },
    { name: "extra-3.png", mimeType: "image/png", buffer: pngBuffer },
  ]);

  await expect(uploadedImages).toHaveCount(8);
  await expect(page.locator("main").getByRole("alert")).toContainText("Tối đa 8 ảnh");
  await expect(page.getByText("Đã đủ 8 ảnh")).toBeVisible();
  await expect(addImageButton(page)).toHaveCount(0);
  expect(state.cloudinaryRequests).toHaveLength(1);
});

test("kyLoi503_baoLoi_vanLuuDuoc", async ({ page }) => {
  const state = await setup(page, {
    sign: {
      status: 503,
      body: {
        code: "IMAGE_UPLOAD_NOT_CONFIGURED",
        message: "Chưa cấu hình dịch vụ lưu ảnh",
      },
    },
  });
  await page.goto("/hr/company");

  await expect(page.getByLabel("Tên công ty *")).toBeVisible();
  await page.getByTestId("images-input").setInputFiles({
    name: "a.png",
    mimeType: "image/png",
    buffer: pngBuffer,
  });

  await expect(page.locator("main").getByRole("alert")).toContainText("Chưa cấu hình dịch vụ lưu ảnh");

  // Dù tải ảnh thất bại do dịch vụ lưu ảnh chưa cấu hình, HR vẫn sửa chữ và lưu được bình thường.
  await page.getByLabel("Tên công ty *").fill("Rikkei Global");
  await page.getByRole("button", { name: "Lưu thay đổi" }).click();

  await expect.poll(() => state.puts.length).toBe(1);
  expect(state.puts[0].images).toEqual([]);
  expect(state.puts[0].name).toBe("Rikkei Global");
});

test("cloudinaryLoi_khongBatBanner", async ({ page }) => {
  const state = await setup(page, {
    cloudinary: async (route) => {
      await route.fulfill({
        status: 500,
        headers: cors,
        json: { error: { message: "Internal error" } },
      });
    },
  });
  await page.goto("/hr/company");

  await expect(addImageButton(page)).toBeVisible();
  await page.getByTestId("images-input").setInputFiles({
    name: "a.png",
    mimeType: "image/png",
    buffer: pngBuffer,
  });

  await expect(page.locator("main").getByRole("alert")).toContainText("Không tải được ảnh lên, vui lòng thử lại");
  await expect(page.getByText("Mất kết nối tới máy chủ")).toHaveCount(0);
  // Bảo đảm lỗi đến từ Cloudinary thật sự (không phải request bị chặn trước khi gửi đi).
  expect(state.cloudinaryRequests).toHaveLength(1);
});

test("congKhai_coAnh_hienDungThuTu", async ({ page }) => {
  await setup(page, { images: [B, A] });

  // Kiểm tra trang công ty công khai.
  await page.goto(`/companies/${companyId}`);
  await expect(page.getByRole("heading", { name: "Hình ảnh công ty" })).toBeVisible();
  const publicFirst = page.locator('img[alt="Ảnh giới thiệu công ty 1"]');
  const publicSecond = page.locator('img[alt="Ảnh giới thiệu công ty 2"]');
  await expect(publicFirst).toBeVisible();
  await expect(publicFirst).toHaveAttribute("src", cloudinaryVariant(B, GALLERY_TRANSFORM));
  await expect(publicSecond).toBeVisible();
  await expect(publicSecond).toHaveAttribute("src", cloudinaryVariant(A, GALLERY_TRANSFORM));

  // Kiểm tra trang xem trước của HR.
  await page.goto("/hr/company/preview");
  await expect(page.getByRole("heading", { name: "Hình ảnh công ty" })).toBeVisible();
  const previewFirst = page.locator('img[alt="Ảnh giới thiệu công ty 1"]');
  const previewSecond = page.locator('img[alt="Ảnh giới thiệu công ty 2"]');
  await expect(previewFirst).toBeVisible();
  await expect(previewFirst).toHaveAttribute("src", cloudinaryVariant(B, GALLERY_TRANSFORM));
  await expect(previewSecond).toBeVisible();
  await expect(previewSecond).toHaveAttribute("src", cloudinaryVariant(A, GALLERY_TRANSFORM));
});

test("congKhai_anhLoi_biAn", async ({ page }) => {
  await setup(page, { images: [B, A] });
  await page.route("https://res.cloudinary.com/**/b.png", async (route) => {
    await route.fulfill({ status: 404, headers: cors, body: "" });
  });

  await page.goto(`/companies/${companyId}`);

  const secondImage = page.locator('img[alt="Ảnh giới thiệu công ty 2"]');
  await expect(secondImage).toBeVisible();
  await expect(secondImage).toHaveAttribute("src", cloudinaryVariant(A, GALLERY_TRANSFORM));
  await expect(page.locator('img[alt="Ảnh giới thiệu công ty 1"]')).toHaveCount(0);
});

test("congKhai_khongCoAnh_khongHienKhoi", async ({ page }) => {
  await setup(page);
  await page.goto(`/companies/${companyId}`);

  await expect(page.getByRole("heading", { name: "Rikkei Solutions" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Hình ảnh công ty" })).toHaveCount(0);
});
