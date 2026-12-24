import { expect, test, type APIRequestContext, type Page } from "@playwright/test";
import { mkdir } from "node:fs/promises";
import { join } from "node:path";
import type { User } from "../src/interface/auth";
import { chooseOption } from "./select-menu";

/**
 * NT-12 trên stack dev thật (gateway, profile, assessment, identity, mock): 6 tiêu chí nghiệm thu và ảnh cho
 * docs/api/NT-12-quan-tri.md. Bật frontend ở :3000 (npm run dev), rồi:
 * PLAYWRIGHT_PORT=3000 NT12_LIVE=1 NT12_SCREENSHOT_DIR=../docs/api/screenshots/NT-12 npx playwright test nt12-admin-live
 */
const base = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080/api/v1";
// Gateway chỉ cho phép CORS từ WEB_BASE_URL (mặc định http://localhost:3000): chạy trên frontend dev thật, không phải 127.0.0.1:3101.
test.use({ baseURL: process.env.NT12_WEB_URL ?? "http://localhost:3000" });
type Session = { accessToken: string; user: User };

async function sso(request: APIRequestContext, lmsUserId: string, web = false): Promise<Session> {
  const ticket = await request.post(base + "/auth/dev/sso-ticket", { data: { lmsUserId } });
  expect(ticket.status()).toBe(200);
  const response = await request.post(base + "/auth/sso", {
    headers: web ? { "X-Web-Session": "1" } : {},
    data: { ticket: (await ticket.json()).ticket },
  });
  expect(response.status()).toBe(200);
  return await response.json() as Session;
}

async function signIn(page: Page, lmsUserId: string) {
  // The browser context owns its HttpOnly cookies. Never put an API JWT in storage.
  const session = await sso(page.request, lmsUserId, true);
  expect(session.accessToken).toMatch(/^web-[a-f0-9-]{36}$/);
  await page.addInitScript(value => localStorage.setItem("rikkei-jobs-auth",
    JSON.stringify({ state: { reference: value.accessToken, user: value.user }, version: 0 })), session);
}

test("NT-12: quản trị kỹ năng, trọng số, mẫu phiếu, báo dữ liệu sai và lịch sử thay đổi", async ({ browser, request }, info) => {
  test.skip(process.env.NT12_LIVE !== "1", "Chạy với stack dev (NT12_LIVE=1).");
  test.setTimeout(240_000);
  const admin = await sso(request, "lms-ad-001");
  const candidate = await sso(request, "lms-sv-001");
  const staff = await sso(request, "lms-st-001");
  const auth = (s: Session) => ({ Authorization: "Bearer " + s.accessToken });
  const directory = process.env.NT12_SCREENSHOT_DIR ?? info.outputDir;
  await mkdir(directory, { recursive: true });
  // Ẩn nút dev của Next.js; thanh trên dính của khung che đầu trang khi chụp phần tử dài.
  const hide = "nextjs-portal { display: none !important; } .rs-topbar, .rs-mobilebar { position: static !important; }";

  // Dữ liệu đầu: ứng viên có bằng chứng từ LMS, không còn báo cáo đang chờ, JAVA đang bật.
  expect((await request.post(`${base}/staff/sync/${candidate.user.id}`, { headers: auth(staff) })).ok()).toBeTruthy();
  const open = await (await request.get(`${base}/admin/data-reports?status=OPEN&page=1&size=100`, { headers: auth(admin) })).json();
  for (const report of open.items.filter((r: { userId: string }) => r.userId === candidate.user.id)) {
    await request.put(`${base}/admin/data-reports/${report.id}`, { headers: auth(admin), data: { status: "REJECTED", resolution: "Dọn dữ liệu trước khi chạy thử." } });
  }
  const adminSkills = await (await request.get(`${base}/admin/skills`, { headers: auth(admin) })).json() as { id: string; code: string; name: string; group: string }[];
  const java = adminSkills.find(s => s.code === "JAVA")!;
  await request.put(`${base}/admin/skills/${java.id}`, { headers: auth(admin), data: { name: java.name, group: java.group, active: true } });

  for (const t of await (await request.get(`${base}/admin/evaluation-templates`, { headers: auth(admin) })).json() as { id: string; name: string }[]) {
    if (t.name.startsWith("NT12 ")) await request.delete(`${base}/admin/evaluation-templates/${t.id}`, { headers: auth(admin) });
  }
  for (const s of adminSkills.filter(s => s.code.startsWith("NT12_"))) await request.delete(`${base}/admin/skills/${s.id}`, { headers: auth(admin) });

  const adminPage = await browser.newPage({ viewport: { width: 1440, height: 1000 } });
  await signIn(adminPage, "lms-ad-001");
  const candidatePage = await browser.newPage({ viewport: { width: 1280, height: 1000 } });
  await signIn(candidatePage, "lms-sv-001");

  // 1. Thêm kỹ năng mới → có ở danh mục dùng cho form JD và kỹ năng tự khai.
  const code = `NT12_KOTLIN_${Date.now() % 100000}`;
  await adminPage.goto("/admin/skills");
  await adminPage.getByRole("button", { name: "Thêm kỹ năng" }).first().click();
  const addPanel = adminPage.getByRole("region", { name: "Thêm kỹ năng" });
  await addPanel.getByLabel("Mã kỹ năng").fill(code);
  await addPanel.getByLabel("Tên hiển thị").fill("Kotlin");
  await addPanel.getByLabel("Nhóm").fill("Backend");
  await addPanel.getByRole("button", { name: "Thêm kỹ năng" }).click();
  await expect(adminPage.getByRole("status").filter({ hasText: "Đã thêm kỹ năng Kotlin" })).toBeVisible();
  const catalog = await (await request.get(`${base}/skills`)).json() as { code: string }[];
  expect(catalog.some(s => s.code === code)).toBeTruthy();

  // 5. Tắt kỹ năng đã có bằng chứng → dữ liệu cũ còn nguyên.
  const javaRow = adminPage.getByRole("row").filter({ has: adminPage.getByText("JAVA", { exact: true }) });
  await javaRow.getByRole("button", { name: "Tắt" }).click();
  await adminPage.getByRole("button", { name: "Tắt kỹ năng" }).click();
  await expect(adminPage.getByRole("status").filter({ hasText: "Đã tắt kỹ năng" })).toBeVisible();
  await adminPage.locator(".adm").screenshot({ path: join(directory, "skills.png"), style: hide });

  await candidatePage.goto("/candidate/profile");
  const javaSkill = candidatePage.getByTestId("skill-row").filter({ has: candidatePage.getByText("Java", { exact: true }) });
  await expect(javaSkill).toBeVisible({ timeout: 30_000 });
  await javaSkill.getByRole("button", { name: /Bằng chứng \(/ }).click();
  await expect(javaSkill.getByText("Lập trình Java")).toBeVisible();

  // 2. Trọng số tổng khác 100 → báo lỗi.
  await adminPage.goto("/admin/score-weights");
  await adminPage.getByLabel("Học tập (LMS)", { exact: true }).fill("40");
  await expect(adminPage.getByText("Thừa 10%")).toBeVisible();
  await adminPage.getByRole("button", { name: "Lưu trọng số" }).click();
  await expect(adminPage.locator(".adm").getByRole("alert")).toContainText("Tổng trọng số phải bằng 100 (hiện tại: 110)");
  await adminPage.locator(".adm").screenshot({ path: join(directory, "weights-error.png"), style: hide });
  await adminPage.getByRole("button", { name: "Hoàn tác" }).click();

  // Mẫu phiếu: thêm mẫu mới với tiêu chí gắn kỹ năng.
  const templateName = `NT12 Giữa kỳ ${Date.now() % 100000}`;
  await adminPage.goto("/admin/evaluation-templates");
  await adminPage.getByRole("button", { name: "Thêm mẫu phiếu" }).first().click();
  const editor = adminPage.getByRole("form", { name: "Thêm mẫu phiếu" });
  await editor.getByLabel("Tên mẫu phiếu").fill(templateName);
  await editor.getByLabel(/Vị trí áp dụng/).fill("Java Backend");
  // JAVA vừa bị tắt ở bước trên nên không chọn mới được; dùng kỹ năng đang bật.
  await chooseOption(editor.getByLabel("Kỹ năng của tiêu chí 1"), "SPRING_BOOT");
  await editor.getByLabel("Mô tả").first().fill("Xây dựng chức năng với Spring Boot");
  await editor.getByRole("button", { name: "Thêm tiêu chí" }).click();
  await chooseOption(editor.getByLabel("Kỹ năng của tiêu chí 2"), "SQL");
  await editor.getByLabel("Mô tả").nth(1).fill("Truy vấn và thiết kế bảng");
  await editor.getByLabel(/Trọng số/).nth(0).fill("2");
  await editor.getByRole("button", { name: "Thêm mẫu phiếu" }).click();
  await expect(adminPage.getByRole("status").filter({ hasText: `Đã thêm mẫu ${templateName}` })).toBeVisible();
  const card = adminPage.getByRole("article", { name: templateName });
  await expect(card.getByText("66,67%")).toBeVisible();
  await adminPage.locator(".adm").screenshot({ path: join(directory, "templates.png"), style: hide });

  // 4. Ứng viên báo sai → ADMIN thấy, sửa bằng chứng (3. bắt buộc lý do), đóng báo cáo → ứng viên thấy kết quả.
  await javaSkill.getByRole("button", { name: "Báo dữ liệu sai" }).first().click();
  await javaSkill.getByLabel("Dữ liệu sai thế nào?").fill("Điểm môn Lập trình Java sau phúc khảo là 9.");
  await javaSkill.getByRole("button", { name: "Gửi báo cáo" }).click();
  await expect(javaSkill.getByText("đang chờ quản trị xử lý")).toBeVisible();
  await javaSkill.screenshot({ path: join(directory, "candidate-report.png"), style: hide });

  await adminPage.goto("/admin/data-reports");
  const report = adminPage.getByRole("listitem", { name: `Báo cáo của ${candidate.user.fullName}` }).first();
  await expect(report).toContainText("Điểm môn Lập trình Java sau phúc khảo là 9.");
  const score = report.getByLabel("Điểm (0–100)");
  const before = Number(await score.inputValue());
  const after = before === 90 ? 85 : 90;
  await score.fill(String(after));
  await report.getByRole("button", { name: "Lưu bằng chứng" }).click();
  await expect(report.getByText("Phải nhập lý do sửa")).toBeVisible();
  await report.getByLabel(/Lý do sửa/).fill("Phúc khảo môn Lập trình Java");
  await report.getByRole("button", { name: "Lưu bằng chứng" }).click();
  await expect(report.getByRole("status")).toContainText("Đã sửa bằng chứng");
  await report.getByLabel("Kết quả gửi ứng viên").fill(`Đã sửa điểm thành ${after} theo kết quả phúc khảo.`);
  await adminPage.locator(".adm").screenshot({ path: join(directory, "reports.png"), style: hide });
  await report.getByRole("button", { name: "Đóng báo cáo" }).click();
  await expect(adminPage.getByText("Không có báo cáo nào đang chờ xử lý.")).toBeVisible();

  await candidatePage.reload();
  const mine = candidatePage.getByRole("region", { name: "Báo cáo dữ liệu sai của tôi" });
  await expect(mine).toContainText(`Đã sửa điểm thành ${after}`);
  await expect(mine).toContainText("Đã xử lý");
  await mine.screenshot({ path: join(directory, "candidate-result.png"), style: hide });

  // Lịch sử thay đổi có dòng score cũ → mới kèm lý do.
  await adminPage.goto("/admin/change-logs");
  await chooseOption(adminPage.getByLabel("Loại dữ liệu", { exact: true }), "EVIDENCE");
  const scoreRow = adminPage.getByRole("row").filter({ hasText: "Phúc khảo môn Lập trình Java" }).first();
  await expect(scoreRow).toContainText(String(after));
  await chooseOption(adminPage.getByLabel("Loại dữ liệu", { exact: true }), "");
  await expect(adminPage.getByRole("row").filter({ hasText: templateName }).first()).toBeVisible();
  await adminPage.locator(".adm").screenshot({ path: join(directory, "change-logs.png"), style: hide });

  // Màn hình hẹp.
  await adminPage.setViewportSize({ width: 390, height: 844 });
  await adminPage.goto("/admin/evaluation-templates");
  await expect(adminPage.getByRole("article", { name: templateName })).toBeVisible();
  expect(await adminPage.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBeTruthy();
  await adminPage.screenshot({ path: join(directory, "mobile.png"), fullPage: false, style: hide });

  // 6. Vai trò khác gọi /admin/* → 403; cán bộ mở trang quản trị thấy 403.
  const hr = await request.post(base + "/auth/login", { data: { email: "hr1@rikkeijobs.test", password: "Test@123" } });
  const mentor = await sso(request, "lms-mt-001");
  for (const token of [candidate.accessToken, staff.accessToken, mentor.accessToken, (await hr.json()).accessToken]) {
    for (const path of ["/admin/skills", "/admin/score-weights", "/admin/evaluation-templates", "/admin/data-reports", "/admin/change-logs"]) {
      expect((await request.get(base + path, { headers: { Authorization: "Bearer " + token } })).status(), path).toBe(403);
    }
  }
  const staffPage = await browser.newPage();
  await signIn(staffPage, "lms-st-001");
  await staffPage.goto("/admin/skills");
  await expect(staffPage.getByText("403 · Không có quyền truy cập")).toBeVisible();

  // Dọn: bật lại JAVA, xoá kỹ năng và mẫu phiếu vừa thêm (chưa có dữ liệu nên xoá hẳn).
  await request.put(`${base}/admin/skills/${java.id}`, { headers: auth(admin), data: { name: java.name, group: java.group, active: true, reason: "Dọn sau chạy thử" } });
  const created = (await (await request.get(`${base}/admin/skills`, { headers: auth(admin) })).json() as { id: string; code: string }[]).find(s => s.code === code);
  if (created) await request.delete(`${base}/admin/skills/${created.id}?reason=${encodeURIComponent("Dọn sau chạy thử")}`, { headers: auth(admin) });
  const templates = await (await request.get(`${base}/admin/evaluation-templates`, { headers: auth(admin) })).json() as { id: string; name: string }[];
  const template = templates.find(t => t.name === templateName);
  if (template) await request.delete(`${base}/admin/evaluation-templates/${template.id}?reason=${encodeURIComponent("Dọn sau chạy thử")}`, { headers: auth(admin) });
});
