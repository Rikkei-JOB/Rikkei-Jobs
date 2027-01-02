import { test, expect, type Page } from "@playwright/test";

/**
 * UI-03: ô "Tỉnh/Thành phố" của công ty là ô chọn một tỉnh trong danh mục (giống form chi nhánh),
 * còn `city` gửi lên vẫn là TÊN tỉnh (không phải mã).
 */

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
};

/** Danh mục tỉnh/thành giả lập cho GET /companies/provinces (cùng mẫu với dn05-hr-branches). */
const provinces = [
  { code: "HA_NOI", name: "Hà Nội" },
  { code: "DA_NANG", name: "Đà Nẵng" },
  { code: "HO_CHI_MINH", name: "Hồ Chí Minh" },
];

const timestamp = "2026-11-25T02:00:00Z";

function signInScript(page: Page, user: Record<string, unknown>) {
  return page.addInitScript(
    authUser =>
      localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user: authUser }, version: 0 })),
    user,
  );
}

/** Đăng nhập cán bộ và giả lập API trang /staff/companies; trả về các body POST /staff/companies đã nhận. */
async function staffFixture(page: Page) {
  const user = { id: "staff-user", fullName: "Cán bộ Thử", email: "staff@example.test", role: "STAFF", companyId: null, mustChangePassword: false };
  const created: Record<string, unknown>[] = [];
  await signInScript(page, user);
  await page.route("**/api/v1/**", async route => {
    const request = route.request();
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const path = new URL(request.url()).pathname;
    const json = (body: unknown, status = 200) => route.fulfill({ status, headers: cors, json: body });
    if (path.endsWith("/auth/me")) return json(user);
    if (path.endsWith("/companies/provinces")) return json(provinces);
    if (request.method() === "POST" && path.endsWith("/staff/companies")) {
      const body = request.postDataJSON() as Record<string, unknown>;
      created.push(body);
      return json({ id: "new-co", status: "ACTIVE", logoUrl: null, images: [], createdAt: timestamp, updatedAt: timestamp, ...body }, 201);
    }
    if (request.method() === "GET" && path.endsWith("/staff/companies/new-co")) {
      const body = created.at(-1) ?? {};
      return json({ id: "new-co", status: "ACTIVE", logoUrl: null, images: [], createdAt: timestamp, updatedAt: timestamp, hrAccounts: [], lock: null, ...body });
    }
    return json({ items: [], total: 0, page: 1, size: 20 });
  });
  return created;
}

async function openCreateDialog(page: Page) {
  await page.goto("/staff/companies");
  await page.getByRole("button", { name: "+ Tạo công ty" }).click();
  const dialog = page.getByRole("dialog", { name: "Tạo công ty" });
  await expect(dialog).toBeVisible();
  await dialog.locator("#create-company-name").fill("Công ty Thử");
  await dialog.locator("#create-company-taxCode").fill("0101234567");
  return dialog;
}

async function submitAndReadBody(page: Page, created: Record<string, unknown>[]) {
  await page.getByRole("dialog", { name: "Tạo công ty" }).getByRole("button", { name: "Tạo công ty", exact: true }).click();
  await expect.poll(() => created.length).toBe(1);
  return created[0];
}

test("staffTaoCongTy_goKhongDau_guiTenTinh", async ({ page }) => {
  const created = await staffFixture(page);
  const dialog = await openCreateDialog(page);

  await expect(dialog.getByText("Tỉnh/Thành phố", { exact: true })).toBeVisible();
  const city = dialog.locator("#create-company-city");
  await city.click();
  await city.fill("da nang");
  await page.getByRole("option", { name: "Đà Nẵng", exact: true }).click();
  await expect(city).toHaveValue("Đà Nẵng");

  const body = await submitAndReadBody(page, created);
  expect(body.city).toBe("Đà Nẵng");
});

test("staffTaoCongTy_khongChonTinh_guiNull", async ({ page }) => {
  const created = await staffFixture(page);
  await openCreateDialog(page);

  const body = await submitAndReadBody(page, created);
  expect(body.city).toBeNull();
});

test("staffTaoCongTy_chonRoiXoa_guiNull", async ({ page }) => {
  const created = await staffFixture(page);
  const dialog = await openCreateDialog(page);

  const city = dialog.locator("#create-company-city");
  await city.click();
  await page.getByRole("option", { name: "Hà Nội", exact: true }).click();
  await expect(city).toHaveValue("Hà Nội");
  await dialog.getByRole("button", { name: "Xoá lựa chọn" }).click();
  await expect(city).toHaveValue("");

  const body = await submitAndReadBody(page, created);
  expect(body.city).toBeNull();
});

/** Đăng nhập HR và giả lập API trang /hr/company; trả về các body PUT /companies/me đã nhận. */
async function hrFixture(page: Page, { city, provincesFail = false }: { city: string | null; provincesFail?: boolean }) {
  const user = { id: "hr-user", fullName: "HR Thử", email: "hr@example.test", role: "HR", companyId: "company-1", mustChangePassword: false };
  let company: Record<string, unknown> = {
    id: "company-1",
    name: "Rikkei Solutions",
    taxCode: "0100000000",
    industry: null,
    size: null,
    address: null,
    city,
    website: null,
    logoUrl: null,
    description: null,
    images: [],
    status: "ACTIVE",
    createdAt: timestamp,
    updatedAt: timestamp,
  };
  const puts: Record<string, unknown>[] = [];
  await signInScript(page, user);
  await page.route("**/api/v1/**", async route => {
    const request = route.request();
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const path = new URL(request.url()).pathname;
    const json = (body: unknown, status = 200) => route.fulfill({ status, headers: cors, json: body });
    if (path.endsWith("/auth/me")) return json(user);
    if (path.endsWith("/companies/provinces")) {
      return provincesFail ? json({ code: "INTERNAL_ERROR", message: "Lỗi" }, 500) : json(provinces);
    }
    if (request.method() === "GET" && path.endsWith("/companies/me")) return json(company);
    if (request.method() === "PUT" && path.endsWith("/companies/me")) {
      const body = request.postDataJSON() as Record<string, unknown>;
      puts.push(body);
      company = { ...company, ...body };
      return json(company);
    }
    if (path.endsWith("/companies/me/branches")) return json([]);
    return json({ items: [], total: 0, page: 1, size: 20 });
  });
  await page.goto("/hr/company");
  await page.getByRole("tab", { name: "Thông tin liên hệ" }).click();
  return puts;
}

async function saveAndReadBody(page: Page, puts: Record<string, unknown>[]) {
  await page.getByRole("button", { name: "Lưu thay đổi" }).click();
  await expect.poll(() => puts.length).toBe(1);
  return puts[0];
}

test("hrCongTy_cityChuan_hienTenVaKhongDirty", async ({ page }) => {
  await hrFixture(page, { city: "Hà Nội" });

  await expect(page.getByText("Tỉnh/Thành phố", { exact: true })).toBeVisible();
  await expect(page.locator("#city")).toHaveValue("Hà Nội");
  // Chờ danh mục tải xong (ô hết khoá) rồi mới kiểm, để bắt cả trường hợp form bị đổi sau khi danh mục về.
  await expect(page.locator("#city")).toBeEnabled();
  await expect(page.getByText("Có thay đổi chưa lưu")).toHaveCount(0);
});

test("hrCongTy_cityNull_oTrongVaKhongDirty", async ({ page }) => {
  await hrFixture(page, { city: null });

  await expect(page.locator("#city")).toBeEnabled();
  await expect(page.locator("#city")).toHaveValue("");
  await expect(page.getByText("Có thay đổi chưa lưu")).toHaveCount(0);
});

test("hrCongTy_cityDangNFD_vanChonDungTinh", async ({ page }) => {
  // Tên dán từ nguồn lưu dạng tổ hợp (NFD, ví dụ macOS) vẫn phải khớp tỉnh trong danh mục.
  await hrFixture(page, { city: "Hà Nội".normalize("NFD") });

  await expect(page.locator("#city")).toHaveValue("Hà Nội");
  await expect(page.getByText("Có thay đổi chưa lưu")).toHaveCount(0);
});

test("hrCongTy_cityQuaDai_focusOTinhKhiLuu", async ({ page }) => {
  // Tên cũ quá 100 ký tự không qua được kiểm tra: bấm lưu thì con trỏ nhảy vào ô tỉnh để sửa.
  const puts = await hrFixture(page, { city: "x".repeat(101) });

  await expect(page.locator("#city")).toBeEnabled();
  await page.getByRole("button", { name: "Lưu thay đổi" }).click();
  await expect(page.getByText("Thành phố tối đa 100 ký tự")).toBeVisible();
  await expect(page.locator("#city")).toBeFocused();
  expect(puts).toHaveLength(0);
});

test("hrCongTy_cityLa_giuNguyenKhiLuuTruongKhac", async ({ page }) => {
  const puts = await hrFixture(page, { city: "HN" });

  await expect(page.locator("#city")).toHaveValue("HN");
  await expect(page.locator("#city")).toBeEnabled();
  await expect(page.getByText("Có thay đổi chưa lưu")).toHaveCount(0);
  await page.locator("#address").fill("Số 1 Duy Tân");

  const body = await saveAndReadBody(page, puts);
  expect(body.city).toBe("HN");
  expect(body.address).toBe("Số 1 Duy Tân");
});

test("hrCongTy_chonTinhMoi_guiTenTinh", async ({ page }) => {
  const puts = await hrFixture(page, { city: "Hà Nội" });

  const city = page.locator("#city");
  await expect(city).toHaveValue("Hà Nội");
  await city.click();
  await city.fill("ho chi");
  await page.getByRole("option", { name: "Hồ Chí Minh", exact: true }).click();
  await expect(city).toHaveValue("Hồ Chí Minh");

  const body = await saveAndReadBody(page, puts);
  expect(body.city).toBe("Hồ Chí Minh");
});

test("hrCongTy_xoaTinh_guiNull", async ({ page }) => {
  const puts = await hrFixture(page, { city: "Hà Nội" });

  await expect(page.locator("#city")).toHaveValue("Hà Nội");
  await page.getByRole("button", { name: "Xoá lựa chọn" }).click();
  await expect(page.locator("#city")).toHaveValue("");

  const body = await saveAndReadBody(page, puts);
  expect(body.city).toBeNull();
});

test("hrCongTy_loiDanhSachTinh_vanLuuTruongKhac", async ({ page }) => {
  const puts = await hrFixture(page, { city: "Hà Nội", provincesFail: true });

  await expect(page.getByText("Không tải được danh sách tỉnh/thành")).toBeVisible();
  // Nhãn "Tỉnh/Thành phố" vẫn trỏ tới một ô thật (đang khoá) thay vì id không tồn tại.
  await expect(page.getByLabel("Tỉnh/Thành phố", { exact: true })).toBeDisabled();
  await page.locator("#address").fill("Số 1 Duy Tân");

  const body = await saveAndReadBody(page, puts);
  expect(body.city).toBe("Hà Nội");
});
