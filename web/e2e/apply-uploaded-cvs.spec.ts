import { test, expect, type Page } from "@playwright/test";
import { signIn, apiFixtures, jobId } from "./ut01-fixtures";

const savedCv = { id: "50000000-0000-0000-0000-000000000001", name: "CV Nguyễn.pdf", sizeBytes: 1024, createdAt: "2026-11-26T01:00:00Z" };
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,POST,DELETE,OPTIONS" };
async function setup(page: Page, initial = false) {
  await signIn(page); await apiFixtures(page);
  let saved = initial;
  await page.route("**/api/v1/profile/uploaded-cvs", async route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    if (route.request().method() === "POST") { saved = true; return route.fulfill({ status: 201, headers: cors, json: savedCv }); }
    return route.fulfill({ headers: cors, json: saved ? [savedCv] : [] });
  });
  await page.goto(`/candidate/applications/new?jobId=${jobId}`);
}
const file = { name: "CV Nguyễn.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.7 fixture") };

test("a late initial library response cannot replace a newly saved CV", async ({ page }) => {
  await signIn(page); await apiFixtures(page);
  let release!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  await page.route("**/api/v1/profile/uploaded-cvs", async route => {
    if (route.request().method() === "POST") return route.fulfill({ status: 201, headers: cors, json: savedCv });
    await pending; return route.fulfill({ headers: cors, json: [] });
  });
  try {
    await page.goto(`/candidate/applications/new?jobId=${jobId}`);
    await page.getByRole("tab", { name: "Tải CV mới" }).click();
    await page.getByLabel("Chọn tệp CV").setInputFiles(file);
    await page.getByRole("button", { name: "Tải lên và lưu" }).click();
    await expect(page.getByRole("radio", { name: savedCv.name, exact: true })).toBeChecked();
    const response = page.waitForResponse(r => r.request().method() === "GET" && r.url().endsWith("/profile/uploaded-cvs"));
    release(); await response;
    // Process the response and a render before checking that the authoritative save survives.
    await page.getByRole("tab", { name: "CV hệ thống" }).click();
    await page.getByRole("tab", { name: "CV đã tải" }).click();
    await expect(page.getByRole("radio", { name: savedCv.name, exact: true })).toBeVisible();
  } finally { release(); }
});

test("saves a PDF independently and reuses it after reload", async ({ page }) => {
  await setup(page);
  await page.getByRole("tab", { name: "Tải CV mới" }).click();
  await page.getByLabel("Chọn tệp CV").setInputFiles(file);
  const upload = page.waitForRequest(r => r.method() === "POST" && r.url().endsWith("/profile/uploaded-cvs"));
  await page.getByRole("button", { name: "Tải lên và lưu" }).click();
  expect((await upload).headers()["content-type"]).toContain("multipart/form-data; boundary=");
  await expect(page.getByRole("radio", { name: savedCv.name, exact: true })).toBeChecked();
  await page.reload();
  await page.getByRole("tab", { name: "CV đã tải" }).click();
  await page.getByRole("radio", { name: savedCv.name, exact: true }).check();
  const submission = page.waitForRequest(r => r.method() === "POST" && r.url().endsWith("/apply"));
  await page.getByRole("button", { name: "Gửi ứng tuyển", exact: true }).click();
  expect((await submission).postDataJSON().cvId).toBe(savedCv.id);
});

test("changing source clears the effective selection and preserves the letter", async ({ page }) => {
  await setup(page, true);
  await page.getByRole("radio", { name: "CV Backend", exact: true }).check();
  await page.getByLabel("Thư giới thiệu").fill("Giữ nội dung này");
  await page.getByRole("tab", { name: "CV đã tải" }).click();
  await expect(page.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeDisabled();
  await page.getByRole("radio", { name: savedCv.name, exact: true }).check();
  await page.getByRole("tab", { name: "Tải CV mới" }).click();
  await expect(page.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeDisabled();
  await expect(page.getByLabel("Thư giới thiệu")).toHaveValue("Giữ nội dung này");
});

test("rejects an oversized file and server failures retain the pending file and letter", async ({ page }) => {
  await setup(page);
  await page.getByRole("tab", { name: "Tải CV mới" }).click();
  await page.getByLabel("Chọn tệp CV").setInputFiles({ ...file, buffer: Buffer.alloc(5242881) });
  await expect(page.getByRole("alert")).toContainText("5MB");
  await expect(page.getByRole("button", { name: "Tải lên và lưu" })).toBeDisabled();
  await page.getByLabel("Chọn tệp CV").setInputFiles(file);
  await page.getByLabel("Thư giới thiệu").fill("Thư được giữ lại");
  await page.route("**/api/v1/profile/uploaded-cvs", route => route.fulfill({ status: 503, headers: cors, json: { message: "Kho lưu trữ tạm thời không khả dụng" } }));
  await page.getByRole("button", { name: "Tải lên và lưu" }).click();
  await expect(page.getByRole("alert")).toContainText("Kho lưu trữ");
  await expect(page.getByLabel("Thư giới thiệu")).toHaveValue("Thư được giữ lại");
  await expect(page.getByText(file.name, { exact: true })).toBeVisible();
});

test("uncertain save requires checking the library before another upload", async ({ page }) => {
  await setup(page);
  await page.getByRole("tab", { name: "Tải CV mới" }).click();
  await page.getByLabel("Chọn tệp CV").setInputFiles(file);
  await page.route("**/api/v1/profile/uploaded-cvs", async route => {
    if (route.request().method() === "POST") return route.abort("failed");
    return route.fulfill({ headers: cors, json: [savedCv] });
  });
  await page.getByRole("button", { name: "Tải lên và lưu" }).click();
  await expect(page.getByRole("button", { name: "Tải lên và lưu" })).toBeDisabled();
  await page.getByRole("button", { name: "Kiểm tra CV đã lưu" }).click();
  await expect(page.getByRole("radio", { name: savedCv.name, exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeDisabled();
});

test("saved CV failure does not block system CVs", async ({ page }) => {
  await setup(page);
  await page.route("**/api/v1/profile/uploaded-cvs", route => route.fulfill({ status: 500, headers: cors, json: { message: "Không tải được thư viện" } }));
  await page.reload();
  await page.getByRole("radio", { name: "CV Backend", exact: true }).check();
  await expect(page.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeEnabled();
  await page.getByRole("tab", { name: "CV đã tải" }).click();
  await expect(page.getByRole("alert")).toContainText("Không tải được thư viện");
});

test("deletes only after confirmation and clears the selected CV", async ({ page }) => {
  await setup(page, true);
  await page.route(`**/api/v1/profile/uploaded-cvs/${savedCv.id}`, route => route.fulfill({ status: 204, headers: cors }));
  await page.getByRole("tab", { name: "CV đã tải" }).click();
  await page.getByRole("radio", { name: savedCv.name, exact: true }).check();
  await page.getByRole("button", { name: `Xoá ${savedCv.name}` }).click();
  await page.getByRole("button", { name: "Xác nhận xoá CV" }).click();
  await expect(page.getByRole("radio", { name: savedCv.name, exact: true })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeDisabled();
  await expect(page.getByRole("tab", { name: "CV đã tải" })).toBeFocused();
});

test("previews using authenticated PDF bytes and keeps the token out of the link", async ({ page }) => {
  await setup(page, true);
  await page.route(`**/api/v1/profile/cvs/${savedCv.id}/pdf`, route => route.fulfill({ headers: cors, contentType: "application/pdf", body: "%PDF-1.7 fixture" }));
  await page.getByRole("tab", { name: "CV đã tải" }).click();
  const request = page.waitForRequest(r => r.url().endsWith(`/cvs/${savedCv.id}/pdf`));
  await page.getByRole("button", { name: `Xem ${savedCv.name}` }).click();
  expect((await request).headers().authorization).toBe("Bearer test-token");
  await expect(page.getByRole("link", { name: "Mở bản xem trước" })).toHaveAttribute("href", /^blob:/);
});

test("upload lock blocks duplicate requests and closing while saving", async ({ page }) => {
  await setup(page);
  let attempts = 0, release!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  await page.route("**/api/v1/profile/uploaded-cvs", async route => {
    if (route.request().method() !== "POST") return route.fallback();
    attempts++; await pending; return route.fulfill({ status: 201, headers: cors, json: savedCv });
  });
  try {
    await page.getByRole("tab", { name: "Tải CV mới" }).click();
    await page.getByLabel("Chọn tệp CV").setInputFiles(file);
    await page.getByRole("button", { name: "Tải lên và lưu" }).click();
    await expect(page.getByRole("button", { name: "Đang xử lý…", exact: true })).toBeDisabled();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("dialog")).toBeVisible();
    await expect(page.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeDisabled();
    release();
    await expect(page.getByRole("radio", { name: savedCv.name, exact: true })).toBeChecked();
    expect(attempts).toBe(1);
  } finally { release(); }
});

test("keyboard switches sources and selects a CV without a mouse", async ({ page }) => {
  await setup(page, true);
  await page.getByRole("tab", { name: "CV hệ thống" }).focus();
  await page.keyboard.press("ArrowRight");
  await expect(page.getByRole("tab", { name: "CV đã tải" })).toBeFocused();
  await page.keyboard.press("Enter");
  await page.getByRole("radio", { name: savedCv.name, exact: true }).focus();
  await page.keyboard.press("Space");
  await expect(page.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeEnabled();
});

test("account switch discards the previous letter and late library responses", async ({ page }) => {
  await signIn(page); await apiFixtures(page);
  let release!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  await page.route("**/api/v1/profile/uploaded-cvs", async route => {
    if (route.request().headers().authorization === "Bearer test-token") {
      await pending; return route.fulfill({ headers: cors, json: [savedCv] });
    }
    return route.fulfill({ headers: cors, json: [] });
  });
  try {
    await page.goto(`/candidate/applications/new?jobId=${jobId}`);
    await page.getByLabel("Thư giới thiệu").fill("Thư của tài khoản cũ");
    await page.evaluate(() => {
      const session = JSON.parse(localStorage.getItem("rikkei-jobs-auth")!);
      session.state.token = "another-account-token";
      session.state.user.id = "30000000-0000-0000-0000-000000000002";
      localStorage.setItem("rikkei-jobs-auth", JSON.stringify(session));
      window.dispatchEvent(new StorageEvent("storage", { key: "rikkei-jobs-auth", storageArea: localStorage }));
    });
    await expect(page.getByLabel("Thư giới thiệu")).toHaveValue("");
    release();
    await page.getByRole("tab", { name: "CV đã tải" }).click();
    await expect(page.getByText("Bạn chưa tải lên CV nào.")).toBeVisible();
    await expect(page.getByRole("radio", { name: savedCv.name, exact: true })).toHaveCount(0);
    await expect(page.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeDisabled();
  } finally { release(); }
});
