import { test, expect } from "@playwright/test";
import { signIn, apiFixtures, jobId, cvId } from "./ut01-fixtures";

test("selects a CV and submits the introduction once", async ({ page }) => {
  await signIn(page); await apiFixtures(page);
  await page.goto(`/candidate/applications/new?jobId=${jobId}`);
  await expect(page.getByRole("dialog")).toBeVisible();
  await page.getByRole("radio", { name: "CV Backend", exact: true }).check();
  await page.getByLabel("Thư giới thiệu").fill("Tôi muốn ứng tuyển vị trí Java.");
  const request = page.waitForRequest(r => r.method() === "POST" && r.url().endsWith(`/jobs/${jobId}/apply`));
  await page.getByRole("button", { name: "Gửi ứng tuyển", exact: true }).click();
  expect((await request).postDataJSON()).toEqual({ cvId, coverLetter: "Tôi muốn ứng tuyển vị trí Java." });
  await expect(page).toHaveURL(/\/candidate\/applications\/20000000/);
  await expect(page.getByRole("heading", { name: "Java Developer" })).toBeVisible();
});

test("previews the selected system CV in the application dialog", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.setContent("<p>CV Backend</p>");
  const pdf = await page.pdf();
  await signIn(page); await apiFixtures(page);
  const pdfPath = `/profile/cvs/${cvId}/pdf`;
  await page.route(`**/api/v1${pdfPath}`, route => {
    if (route.request().method() === "OPTIONS") return route.fallback();
    return route.fulfill({ headers: { "Access-Control-Allow-Origin": "*" }, contentType: "application/pdf", body: pdf });
  });
  await page.goto(`/candidate/applications/new?jobId=${jobId}`);
  const dialog = page.getByRole("dialog", { name: "Nộp hồ sơ ứng tuyển" });
  const previewButton = dialog.getByRole("button", { name: "Xem trước CV", exact: true });
  const letter = dialog.getByLabel("Thư giới thiệu");
  await expect(dialog.getByRole("radio", { name: "CV Backend" })).toBeVisible();
  await expect(previewButton).toHaveCount(0);
  await letter.fill("Tôi muốn ứng tuyển vị trí Java.");
  await dialog.getByRole("radio", { name: "CV Backend" }).check();
  const request = page.waitForRequest(r => r.method() === "GET" && r.url().endsWith(pdfPath));
  await previewButton.click();
  expect((await request).headers().authorization).toBe("Bearer test-token");
  const preview = dialog.getByRole("img", { name: "Bản xem trước PDF của CV Backend" });
  const canvas = preview.locator("canvas");
  await expect(canvas).toBeVisible();
  const previewBox = (await preview.boundingBox())!;
  const canvasBox = (await canvas.boundingBox())!;
  expect(Math.abs(previewBox.width - canvasBox.width)).toBeLessThanOrEqual(2);
  expect(canvasBox.x + canvasBox.width).toBeLessThanOrEqual(390);
  await expect(dialog.getByRole("link", { name: "Mở PDF trong tab mới" })).toHaveAttribute("href", /^blob:/);
  await dialog.getByRole("radio", { name: "CV Frontend" }).check();
  await expect(preview).toHaveCount(0);
  await expect(letter).toHaveValue("Tôi muốn ứng tuyển vị trí Java.");
});

test("creating the first CV resumes the application with its letter and the new CV", async ({ page }) => {
  await signIn(page); await apiFixtures(page);
  const cv = { id: cvId, name: "CV Java mới", targetPosition: "Java Developer", sections: [] };
  let created = false;
  await page.route("**/api/v1/profile/cvs", async route => {
    const headers = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Headers": "Authorization,Content-Type",
      "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
    };
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers });
    if (route.request().method() === "POST") {
      created = true;
      return route.fulfill({ status: 201, headers, json: cv });
    }
    return route.fulfill({ headers, json: created ? [cv] : [] });
  });
  await page.route(`**/api/v1/profile/cvs/${cv.id}`, route => route.fulfill({
    headers: { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization" },
    ...(route.request().method() === "OPTIONS" ? { status: 204 } : { json: cv }),
  }));
  const applicationPath = `/candidate/applications/new?jobId=${jobId}`;
  const coverLetter = "Tôi muốn ứng tuyển vị trí Java.\nĐây là thư giới thiệu của tôi.";
  await page.goto(applicationPath);
  await expect(page.getByText("Bạn chưa có CV để ứng tuyển.")).toBeVisible();
  await expect(page.getByRole("button", { name: "Gửi ứng tuyển", exact: true })).toBeDisabled();
  await page.getByLabel("Thư giới thiệu").fill(coverLetter);
  await page.getByRole("link", { name: "Tạo CV", exact: true }).click();
  await page.getByRole("button", { name: "Tạo CV mới", exact: true }).click();
  await page.getByLabel("Tên CV").fill(cv.name);
  await page.getByLabel("Vị trí ứng tuyển").fill(cv.targetPosition);
  await page.getByRole("button", { name: "Tạo CV", exact: true }).click();

  await expect(page).toHaveURL(applicationPath);
  const dialog = page.getByRole("dialog", { name: "Nộp hồ sơ ứng tuyển" });
  await expect(dialog.getByLabel("Thư giới thiệu")).toHaveValue(coverLetter);
  await expect(dialog.getByRole("radio", { name: cv.name })).toBeChecked();
  const request = page.waitForRequest(r => r.method() === "POST" && r.url().endsWith(`/jobs/${jobId}/apply`));
  await dialog.getByRole("button", { name: "Gửi ứng tuyển", exact: true }).click();
  expect((await request).postDataJSON()).toEqual({ cvId, coverLetter });
});

test("requires a candidate session", async ({ page }) => {
  await page.goto(`/candidate/applications/new?jobId=${jobId}`);
  await expect(page).toHaveURL(/\/login/);
});

test("closed JD keeps the introduction and does not report success", async ({ page }) => {
  await signIn(page); await apiFixtures(page);
  await page.route(`**/api/v1/recruitment/jobs/${jobId}/apply`, route => route.fulfill({ status: 409,
    headers: { "Access-Control-Allow-Origin": "*" }, json: { code: "CONFLICT", message: "Vị trí hiện không nhận hồ sơ ứng tuyển." } }));
  await page.goto(`/candidate/applications/new?jobId=${jobId}`);
  await page.getByRole("radio", { name: "CV Backend", exact: true }).check();
  await page.getByLabel("Thư giới thiệu").fill("Giữ lại nội dung này.");
  await page.getByRole("button", { name: "Gửi ứng tuyển", exact: true }).click();
  await expect(page.getByRole("alert")).toContainText("Vị trí hiện không nhận hồ sơ ứng tuyển.");
  await expect(page.getByLabel("Thư giới thiệu")).toHaveValue("Giữ lại nội dung này.");
  await expect(page.getByRole("dialog")).toBeVisible();
});

test("mobile apply dialog fits the viewport and can be dismissed by keyboard", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await signIn(page); await apiFixtures(page);
  await page.goto(`/candidate/applications/new?jobId=${jobId}`);
  const dialog = page.getByRole("dialog");
  await expect(dialog).toBeVisible();
  const box = await dialog.boundingBox();
  expect(box?.width).toBeLessThanOrEqual(390);
  expect(box?.x).toBeGreaterThanOrEqual(0);
  await page.keyboard.press("Escape");
  await expect(page).toHaveURL(/\/candidate\/applications$/);
});
