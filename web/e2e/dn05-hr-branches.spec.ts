import { test, expect, type Locator, type Page } from "@playwright/test";

type BranchStatus = "ACTIVE" | "INACTIVE";

interface MockBranch {
  id: string;
  name: string;
  city: string;
  provinceCode: string | null;
  address: string;
  status: BranchStatus;
  createdAt: string;
  updatedAt: string;
}

interface BranchBody {
  name: string;
  provinceCode: string;
  address: string;
}

interface StatusBody {
  status: BranchStatus;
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

const defaultTimestamp = "2026-11-25T02:00:00Z";

/** Danh mục tỉnh/thành giả lập cho GET /companies/provinces. */
const provinces = [
  { code: "HA_NOI", name: "Hà Nội" },
  { code: "DA_NANG", name: "Đà Nẵng" },
  { code: "HO_CHI_MINH", name: "Hồ Chí Minh" },
];

/** Tên tỉnh theo mã (backend tự đặt `city` từ mã tỉnh). */
const provinceName = (code: string) => provinces.find((p) => p.code === code)?.name ?? code;

/** Chọn tỉnh/thành trong ô Combobox: mở ô, gõ tên (hoặc để trống để xem đủ danh sách), bấm mục có tên đó. */
async function chooseProvince(dialog: Locator, name: string, query = name) {
  const input = dialog.locator("#branch-province");
  await input.click();
  if (query) await input.fill(query);
  await dialog.page().getByRole("option", { name, exact: true }).click();
}

/** Giả lập phiên đăng nhập HR và các API /api/v1/** cho tab Chi nhánh tại /hr/company. */
async function fixture(page: Page, initialBranches: MockBranch[] = []) {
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
    createdAt: defaultTimestamp,
    updatedAt: defaultTimestamp,
  };

  const state = {
    branches: initialBranches.map((b) => ({ ...b })),
    getCount: 0,
    postBodies: [] as BranchBody[],
    putRequests: [] as { id: string; body: BranchBody }[],
    patchRequests: [] as { id: string; body: StatusBody }[],
    postError: null as MockErrorResponse | null,
    // Bật để GET /companies/provinces trả 500 (kiểm lỗi tải danh sách).
    provincesFail: false,
  };

  await page.addInitScript(
    (u) =>
      localStorage.setItem(
        "rikkei-jobs-auth",
        JSON.stringify({ state: { token: "test-token", user: u }, version: 0 }),
      ),
    user,
  );

  await page.route("**/api/v1/**", (route) => {
    const request = route.request();
    const method = request.method();
    if (method === "OPTIONS") {
      return route.fulfill({ status: 204, headers: cors });
    }

    const pathname = new URL(request.url()).pathname;
    const json = (data: unknown, status = 200) =>
      route.fulfill({ status, headers: cors, json: data });

    if (method === "GET" && pathname.endsWith("/auth/me")) {
      return json(user);
    }

    if (method === "GET" && pathname.endsWith("/companies/me/jobs")) {
      return json({ items: [], total: 0, page: 1, size: 100 });
    }

    if (method === "GET" && pathname.endsWith("/companies/provinces")) {
      return state.provincesFail
        ? json({ code: "INTERNAL_ERROR", message: "Lỗi hệ thống" }, 500)
        : json(provinces);
    }

    if (pathname.endsWith("/companies/me/branches")) {
      if (method === "GET") {
        state.getCount += 1;
        return json(state.branches);
      }

      if (method === "POST") {
        const body = request.postDataJSON() as BranchBody;
        state.postBodies.push(body);
        if (state.postError) {
          return json(state.postError.body, state.postError.status);
        }

        const now = "2026-12-08T03:00:00Z";
        const created: MockBranch = {
          id: `branch-${state.branches.length + 1}`,
          name: body.name,
          city: provinceName(body.provinceCode),
          provinceCode: body.provinceCode,
          address: body.address,
          status: "ACTIVE",
          createdAt: now,
          updatedAt: now,
        };
        state.branches.push(created);
        return json(created, 201);
      }
    }

    const branchStatusMatch = pathname.match(/\/companies\/me\/branches\/([^/]+)\/status$/);
    if (method === "PATCH" && branchStatusMatch) {
      const id = branchStatusMatch[1];
      const body = request.postDataJSON() as StatusBody;
      state.patchRequests.push({ id, body });

      const target = state.branches.find((b) => b.id === id);
      if (!target) {
        return json({ code: "NOT_FOUND", message: "Không tìm thấy chi nhánh" }, 404);
      }
      target.status = body.status;
      target.updatedAt = "2026-12-08T04:00:00Z";
      return json(target);
    }

    const branchIdMatch = pathname.match(/\/companies\/me\/branches\/([^/]+)$/);
    if (method === "PUT" && branchIdMatch) {
      const id = branchIdMatch[1];
      const body = request.postDataJSON() as BranchBody;
      state.putRequests.push({ id, body });

      const target = state.branches.find((b) => b.id === id);
      if (!target) {
        return json({ code: "NOT_FOUND", message: "Không tìm thấy chi nhánh" }, 404);
      }
      target.name = body.name;
      target.city = provinceName(body.provinceCode);
      target.provinceCode = body.provinceCode;
      target.address = body.address;
      target.updatedAt = "2026-12-08T04:00:00Z";
      return json(target);
    }

    if (method === "GET" && pathname.endsWith("/companies/me")) {
      return json(company);
    }

    return json({});
  });

  return state;
}

test("branches API is called only after opening the tab", async ({ page }) => {
  const state = await fixture(page);
  await page.goto("/hr/company");

  await expect(page.getByRole("heading", { name: "Thông tin cơ bản" })).toBeVisible();
  await expect(page.getByRole("tab", { name: "Chi nhánh", exact: true })).toBeVisible();
  expect(state.getCount).toBe(0);

  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();
  await expect(page.getByText("Chưa có chi nhánh nào.", { exact: true })).toBeVisible();
  expect(state.getCount).toBe(1);
});

test("empty state and add button", async ({ page }) => {
  await fixture(page);
  await page.goto("/hr/company");

  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();
  await expect(page.getByText("Chưa có chi nhánh nào.", { exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Thêm chi nhánh", exact: true })).toBeVisible();
});

test("adds a branch with trimmed values", async ({ page }) => {
  const state = await fixture(page);
  await page.goto("/hr/company");
  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();

  await page.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();
  const dialog = page.getByRole("dialog", { name: "Thêm chi nhánh" });
  await expect(dialog).toBeVisible();

  await dialog.getByLabel("Tên chi nhánh").fill("  Hà Nội  ");
  await chooseProvince(dialog, "Hà Nội");
  await dialog.getByLabel("Địa chỉ").fill(" 1 Phố X ");
  await dialog.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();

  await expect(dialog).toHaveCount(0);
  expect(state.postBodies).toEqual([
    { name: "Hà Nội", provinceCode: "HA_NOI", address: "1 Phố X" },
  ]);

  const row = page.getByRole("listitem").filter({ hasText: "Hà Nội · 1 Phố X" });
  await expect(row).toBeVisible();
  await expect(row.getByText("Hà Nội", { exact: true })).toBeVisible();
  await expect(row.getByText("Đang hoạt động", { exact: true })).toBeVisible();
  await expect(page.getByRole("status").filter({ hasText: "Đã thêm chi nhánh" })).toBeVisible();
});

test("client validation blocks empty and whitespace-only", async ({ page }) => {
  const state = await fixture(page);
  await page.goto("/hr/company");
  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();

  // Lần 1: gửi form hoàn toàn trống.
  await page.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();
  const dialog = page.getByRole("dialog", { name: "Thêm chi nhánh" });
  await dialog.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();

  await expect(dialog.locator("#branch-name-error")).toHaveText("Vui lòng nhập tên chi nhánh");
  await expect(dialog.locator("#branch-province-error")).toHaveText("Vui lòng chọn tỉnh/thành");
  await expect(dialog.locator("#branch-address-error")).toHaveText("Vui lòng nhập địa chỉ");
  expect(state.postBodies).toEqual([]);

  // Đóng và mở lại để reset lỗi cũ, sau đó gửi các trường chỉ toàn khoảng trắng và riêng tên toàn khoảng trắng.
  await dialog.getByRole("button", { name: "Huỷ", exact: true }).click();
  await expect(dialog).toHaveCount(0);

  await page.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();
  await dialog.getByLabel("Tên chi nhánh").fill("    ");
  await dialog.getByLabel("Địa chỉ").fill("   ");
  await dialog.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();

  await expect(dialog.locator("#branch-name-error")).toHaveText("Vui lòng nhập tên chi nhánh");
  await expect(dialog.locator("#branch-province-error")).toHaveText("Vui lòng chọn tỉnh/thành");
  await expect(dialog.locator("#branch-address-error")).toHaveText("Vui lòng nhập địa chỉ");

  await chooseProvince(dialog, "Hà Nội");
  await dialog.getByLabel("Địa chỉ").fill("1 Phố X");
  await dialog.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();

  await expect(dialog.locator("#branch-name-error")).toHaveText("Vui lòng nhập tên chi nhánh");
  expect(state.postBodies).toEqual([]);
});

test("server errors land on the right field", async ({ page }) => {
  const state = await fixture(page);
  await page.goto("/hr/company");
  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();

  await page.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();
  const dialog = page.getByRole("dialog", { name: "Thêm chi nhánh" });
  await dialog.getByLabel("Tên chi nhánh").fill("Trụ sở Hà Nội");
  await chooseProvince(dialog, "Hà Nội");
  await dialog.getByLabel("Địa chỉ").fill("Tầng 5, Toà nhà Sông Đà");

  // 409 CONFLICT -> lỗi hiện ngay dưới ô "Tên chi nhánh".
  state.postError = {
    status: 409,
    body: { code: "CONFLICT", message: "Tên chi nhánh đã tồn tại" },
  };
  await dialog.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();

  await expect(dialog.locator("#branch-name-error")).toHaveText("Tên chi nhánh đã tồn tại");
  await expect(dialog.getByLabel("Tên chi nhánh")).toHaveAttribute("aria-describedby", "branch-name-error");
  await expect(dialog.locator("#branch-province-error")).toHaveCount(0);

  // 400 VALIDATION_ERROR -> lỗi hiện ngay dưới ô "Tỉnh/Thành phố".
  state.postError = {
    status: 400,
    body: {
      code: "VALIDATION_ERROR",
      message: "Dữ liệu không hợp lệ",
      errors: { provinceCode: "Tỉnh/thành không hợp lệ" },
    },
  };
  await dialog.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();

  await expect(dialog.locator("#branch-province-error")).toHaveText("Tỉnh/thành không hợp lệ");
  await expect(dialog.locator("#branch-province")).toHaveAttribute("aria-describedby", "branch-province-error");
  await expect(dialog.locator("#branch-name-error")).toHaveCount(0);
});

test("edits a branch", async ({ page }) => {
  const state = await fixture(page, [
    {
      id: "branch-1",
      name: "Trụ sở Hà Nội",
      city: "Hà Nội",
      provinceCode: "HA_NOI",
      address: "Tầng 5, Toà nhà Sông Đà",
      status: "ACTIVE",
      createdAt: defaultTimestamp,
      updatedAt: defaultTimestamp,
    },
  ]);

  await page.goto("/hr/company");
  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();

  await page.getByRole("button", { name: "Sửa chi nhánh Trụ sở Hà Nội", exact: true }).click();
  const dialog = page.getByRole("dialog", { name: "Sửa chi nhánh" });
  await expect(dialog).toBeVisible();

  await chooseProvince(dialog, "Đà Nẵng");
  await dialog.getByLabel("Địa chỉ").fill("Tầng 12, Toà nhà Keangnam");
  await dialog.getByRole("button", { name: "Lưu thay đổi", exact: true }).click();

  await expect(dialog).toHaveCount(0);
  expect(state.putRequests).toEqual([
    {
      id: "branch-1",
      body: {
        name: "Trụ sở Hà Nội",
        provinceCode: "DA_NANG",
        address: "Tầng 12, Toà nhà Keangnam",
      },
    },
  ]);
  await expect(page.getByText("Đà Nẵng · Tầng 12, Toà nhà Keangnam", { exact: true })).toBeVisible();
  await expect(page.getByRole("status").filter({ hasText: "Đã lưu chi nhánh" })).toBeVisible();
});

test("deactivates after confirm and reactivates", async ({ page }) => {
  const state = await fixture(page, [
    {
      id: "branch-1",
      name: "Chi nhánh Đà Nẵng",
      city: "Đà Nẵng",
      provinceCode: "DA_NANG",
      address: "81 Quang Trung",
      status: "ACTIVE",
      createdAt: defaultTimestamp,
      updatedAt: defaultTimestamp,
    },
  ]);

  await page.goto("/hr/company");
  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();

  const row = page.getByRole("listitem").filter({ hasText: "Chi nhánh Đà Nẵng" });
  await expect(row.getByText("Đang hoạt động", { exact: true })).toBeVisible();

  await page.getByRole("button", { name: "Ngừng hoạt động chi nhánh Chi nhánh Đà Nẵng", exact: true }).click();
  const confirmDialog = page.getByRole("dialog");
  await expect(confirmDialog).toBeVisible();
  expect(state.patchRequests).toHaveLength(0);

  await confirmDialog.getByRole("button", { name: "Ngừng hoạt động", exact: true }).click();
  await expect(confirmDialog).toHaveCount(0);

  expect(state.patchRequests).toEqual([
    { id: "branch-1", body: { status: "INACTIVE" } },
  ]);
  await expect(row.getByText("Ngừng hoạt động", { exact: true })).toBeVisible();

  await page.getByRole("button", { name: "Mở lại chi nhánh Chi nhánh Đà Nẵng", exact: true }).click();
  await expect(row.getByText("Đang hoạt động", { exact: true })).toBeVisible();
  expect(state.patchRequests).toEqual([
    { id: "branch-1", body: { status: "INACTIVE" } },
    { id: "branch-1", body: { status: "ACTIVE" } },
  ]);
});

test("profile save bar is hidden on the branches tab", async ({ page }) => {
  await fixture(page);
  await page.goto("/hr/company");

  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Chi nhánh", exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Lưu thay đổi", exact: true })).toBeHidden();

  await page.getByRole("tab", { name: "Giới thiệu", exact: true }).click();
  await expect(page.getByRole("button", { name: "Lưu thay đổi", exact: true })).toBeVisible();
});

test("province search ignores accents and case", async ({ page }) => {
  await fixture(page);
  await page.goto("/hr/company");
  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();

  await page.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();
  const dialog = page.getByRole("dialog", { name: "Thêm chi nhánh" });
  const input = dialog.locator("#branch-province");

  // Gõ không dấu, không phân biệt hoa thường: chỉ còn "Đà Nẵng".
  await input.click();
  await input.fill("da nang");
  await expect(page.getByRole("option")).toHaveCount(1);
  await expect(page.getByRole("option", { name: "Đà Nẵng", exact: true })).toBeVisible();

  // Không khớp tỉnh nào: hiện thông báo rỗng.
  await input.fill("xyz");
  await expect(page.getByText("Không tìm thấy tỉnh/thành", { exact: true })).toBeVisible();
  await expect(page.getByRole("option")).toHaveCount(0);
});

test("legacy branch without province is flagged and requires a province", async ({ page }) => {
  const state = await fixture(page, [
    {
      id: "branch-1",
      name: "Chi nhánh Bình Dương",
      city: "Bình Dương",
      provinceCode: null,
      address: "12 Đại lộ Bình Dương",
      status: "ACTIVE",
      createdAt: defaultTimestamp,
      updatedAt: defaultTimestamp,
    },
  ]);

  await page.goto("/hr/company");
  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();

  const row = page.getByRole("listitem").filter({ hasText: "Chi nhánh Bình Dương" });
  await expect(row.getByText("Cần cập nhật tỉnh/thành", { exact: true })).toBeVisible();
  await expect(row.getByText("Bình Dương · 12 Đại lộ Bình Dương", { exact: true })).toBeVisible();

  await page.getByRole("button", { name: "Sửa chi nhánh Chi nhánh Bình Dương", exact: true }).click();
  const dialog = page.getByRole("dialog", { name: "Sửa chi nhánh" });
  await dialog.getByRole("button", { name: "Lưu thay đổi", exact: true }).click();

  // Chưa chọn tỉnh thì không gửi PUT.
  await expect(dialog.locator("#branch-province-error")).toHaveText("Vui lòng chọn tỉnh/thành");
  expect(state.putRequests).toEqual([]);

  await chooseProvince(dialog, "Hồ Chí Minh");
  await dialog.getByRole("button", { name: "Lưu thay đổi", exact: true }).click();

  await expect(dialog).toHaveCount(0);
  expect(state.putRequests).toEqual([
    {
      id: "branch-1",
      body: {
        name: "Chi nhánh Bình Dương",
        provinceCode: "HO_CHI_MINH",
        address: "12 Đại lộ Bình Dương",
      },
    },
  ]);
  await expect(row.getByText("Cần cập nhật tỉnh/thành")).toHaveCount(0);
});

test("province list load failure blocks submit and can retry", async ({ page }) => {
  const state = await fixture(page);
  state.provincesFail = true;
  await page.goto("/hr/company");
  await page.getByRole("tab", { name: "Chi nhánh", exact: true }).click();

  await page.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();
  const dialog = page.getByRole("dialog", { name: "Thêm chi nhánh" });
  await expect(dialog.getByText("Không tải được danh sách tỉnh/thành", { exact: true })).toBeVisible();
  await expect(dialog.getByRole("button", { name: "Thử lại", exact: true })).toBeVisible();

  // Không có tỉnh để chọn nên bấm lưu không gửi POST.
  await dialog.getByLabel("Tên chi nhánh").fill("Trụ sở Hà Nội");
  await dialog.getByLabel("Địa chỉ").fill("1 Phố X");
  await dialog.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();
  expect(state.postBodies).toEqual([]);

  // Mock trả thành công rồi bấm "Thử lại": chọn được tỉnh và lưu thành công.
  state.provincesFail = false;
  await dialog.getByRole("button", { name: "Thử lại", exact: true }).click();
  await expect(dialog.locator("#branch-province")).toBeVisible();

  await chooseProvince(dialog, "Hà Nội");
  await dialog.getByRole("button", { name: "Thêm chi nhánh", exact: true }).click();

  await expect(dialog).toHaveCount(0);
  expect(state.postBodies).toEqual([
    { name: "Trụ sở Hà Nội", provinceCode: "HA_NOI", address: "1 Phố X" },
  ]);
});
