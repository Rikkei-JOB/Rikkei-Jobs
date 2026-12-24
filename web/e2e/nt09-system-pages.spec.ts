import { test, expect } from "@playwright/test";
import { cors } from "./candidate-career-fixtures";

/** NT-09: trang 404 thân thiện, thanh "Mất kết nối" khi API không trả lời và tự ẩn khi kết nối lại. */

test("unknown URL shows the friendly 404 page", async ({ page }) => {
  const response = await page.goto("/duong-dan-khong-ton-tai");

  expect(response?.status()).toBe(404);
  await expect(page.getByRole("heading", { name: "Không tìm thấy trang" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Tìm việc làm" })).toHaveAttribute("href", "/jobs");
  await page.getByRole("link", { name: "Về trang chủ" }).click();
  await expect(page).toHaveURL(/\/$/);
});

test("unknown section under a role is a real 404, menu placeholders stay reachable", async ({ request }) => {
  for (const path of ["/hr/khong-co", "/staff/reports/x", "/a/b/c"]) {
    expect((await request.get(path)).status(), path).toBe(404);
  }
  // Mục menu chưa có trang thật vẫn mở được trang "đang hoàn thiện" (trang con của vai trò nào cũng phải sinh đủ).
  for (const path of ["/staff/reports", "/hr/recruitment-report", "/candidate/learning-path"]) {
    expect((await request.get(path)).status(), path).toBe(200);
  }
});

test("API outage shows a banner that clears after reconnecting", async ({ page }) => {
  let apiDown = true;
  await page.route("**/api/v1/**", async (route) => {
    if (route.request().method() === "OPTIONS") {
      return route.fulfill({ status: 204, headers: cors });
    }
    if (apiDown) {
      return route.abort("connectionrefused");
    }
    const json = new URL(route.request().url()).pathname.endsWith("/skills")
      ? []
      : { items: [], total: 0, page: 1, size: 20 };
    return route.fulfill({ status: 200, headers: cors, json });
  });

  await page.goto("/jobs");
  const banner = page.getByTestId("api-connection-banner");
  await expect(banner).toBeVisible();
  await expect(banner).toContainText("Mất kết nối tới máy chủ");
  await expect(banner).toHaveAttribute("role", "alert");

  // Chờ truy vấn hết lượt tự thử lại để kiểm tra chính cơ chế khôi phục của banner.
  await expect(page.getByRole("heading", { name: "Chưa thể tải việc làm" })).toBeVisible();
  apiDown = false;
  await banner.getByRole("button", { name: "Thử lại" }).click();
  await expect(banner).toBeHidden();
  await expect(page.getByRole("heading", { name: "Chưa có tin tuyển dụng đang mở" })).toBeVisible();
});

test("gateway 502 also counts as lost connection", async ({ page }) => {
  await page.route("**/api/v1/**", (route) =>
    route.request().method() === "OPTIONS"
      ? route.fulfill({ status: 204, headers: cors })
      : route.fulfill({ status: 502, headers: cors, body: "Bad Gateway" }),
  );

  await page.goto("/jobs");
  await expect(page.getByTestId("api-connection-banner")).toBeVisible();
});
