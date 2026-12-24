import { test, expect, type Page } from "@playwright/test";
import { signIn, userId } from "./ut01-fixtures";

const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "*" };
const cvId = "a2000000-0000-0000-0000-000000000001", projectId = "a2000000-0000-0000-0000-000000000002";
const jobId = "a2000000-0000-0000-0000-000000000003";
const output = "Thành thạo Kubernetes, nhóm 3 người, giảm 30 phút.";

async function fixtures(page: Page) {
  await signIn(page);
  const calls: string[] = [];
  let status = "DRAFT", text = "Giới thiệu gốc", written = false;
  const draft = () => ({ id: "d1", cvId, section: "SUMMARY", projectId: null, jobId: null, output, status, createdAt: "2026-12-08T01:00:00Z",
    warnings: [{ type: "SKILL", value: "Kubernetes" }, { type: "NUMBER", value: "3" }] });
  const cv = () => ({ id: cvId, name: "CV Java", targetPosition: "Java Developer", template: "RIKKEI", publicUrl: "http://x/p/1",
    createdAt: "2026-12-01T00:00:00Z", updatedAt: "2026-12-01T00:00:00Z", sections: [
      { section: "SUMMARY", label: "Giới thiệu", included: true, allItems: true, text, profileText: "Giới thiệu gốc", items: [] },
      { section: "PROJECTS", label: "Dự án", included: true, allItems: true, text: null, profileText: null, items: [
        { id: projectId, title: "Shop", subtitle: null, period: null, detail: "Công nghệ: Java\nMô tả gốc", profileDetail: "Công nghệ: Java\nMô tả gốc", verified: false, selected: true }] }] });
  await page.route("**/api/v1/**", route => {
    const request = route.request(), path = new URL(request.url()).pathname.replace("/api/v1", "");
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const reply = (json: unknown, code = 200) => route.fulfill({ status: code, headers: cors, json });
    if (request.method() !== "GET") calls.push(`${request.method()} ${path} ${request.postData() ?? ""}`.trim());
    if (path === "/auth/me") return reply({ id: userId, role: "CANDIDATE", fullName: "An", email: "a@example.test", companyId: null, mustChangePassword: false });
    if (path === "/public/jobs") return reply({ items: [{ id: jobId, title: "Backend Java", skills: [], company: { id: "c1", name: "Công ty A" } }], total: 1, page: 1, size: 50 });
    if (path === `/profile/cvs/${cvId}`) return reply(cv());
    if (path === `/profile/cvs/${cvId}/pdf`) return reply({ message: "Không dựng PDF trong test" }, 409);
    if (path === "/profile/cvs") return reply([cv()]);
    if (path === `/cvs/${cvId}/ai-write`) { written = true; return reply(draft(), 201); }
    if (path === `/cvs/${cvId}/ai-drafts`) return reply(written ? [draft()] : []);
    if (path === "/ai-drafts/d1/accept") { status = "ACCEPTED"; text = output; return reply(draft()); }
    if (path === "/ai-drafts/d1/discard") { status = "DISCARDED"; return reply(draft()); }
    return reply([]);
  });
  await page.goto("/candidate/cvs");
  return calls;
}

async function write(page: Page) {
  await page.getByRole("button", { name: "AI viết giúp: Giới thiệu" }).click();
  const dialog = page.getByRole("dialog");
  await dialog.getByRole("button", { name: "Viết", exact: true }).click();
  return dialog;
}

test("compares both versions and highlights only the warned details", async ({ page }) => {
  await fixtures(page);
  const dialog = await write(page);
  await expect(dialog.getByRole("region", { name: "Hiện tại" })).toContainText("Giới thiệu gốc");
  await expect(dialog.getByRole("region", { name: "AI đề xuất" })).toContainText(output);
  // "3" được tô, "30" thì không.
  await expect(dialog.locator("mark")).toHaveText(["Kubernetes", "3"]);
});

test("accepting changes the CV and is kept in history", async ({ page }) => {
  const calls = await fixtures(page);
  await (await write(page)).getByRole("button", { name: "Dùng bản này" }).click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.getByText("Bản AI, chỉ ở CV này")).toHaveCount(1);
  expect(calls).toContain("POST /ai-drafts/d1/accept");
  await page.getByText("Lịch sử AI viết (1)").click();
  await expect(page.getByText("Đã dùng", { exact: true })).toBeVisible();
});

test("discarding leaves the CV unchanged", async ({ page }) => {
  const calls = await fixtures(page);
  await (await write(page)).getByRole("button", { name: "Bỏ" }).click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.getByText("Giới thiệu gốc")).toBeVisible();
  await expect(page.getByText("Bản AI, chỉ ở CV này")).toHaveCount(0);
  expect(calls).not.toContain("POST /ai-drafts/d1/accept");
});

test("each project asks for its own text without the tech line", async ({ page }) => {
  const calls = await fixtures(page);
  await page.getByRole("button", { name: "AI viết giúp: Shop" }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog.getByRole("region", { name: "Hiện tại" }).locator("p")).toHaveText("Mô tả gốc");
  await dialog.getByRole("button", { name: "Viết", exact: true }).click();
  await expect.poll(() => calls).toContain(`POST /cvs/${cvId}/ai-write ${JSON.stringify({ section: "PROJECT", projectId, jobId: null })}`);
});

test("the target job is picked once per CV, used by every section and kept after reload", async ({ page }) => {
  const calls = await fixtures(page);
  const picker = page.getByLabel("Nhắm tới tin tuyển dụng");
  await picker.click();
  await page.getByRole("option", { name: "Backend Java · Công ty A" }).click();
  await expect((await write(page)).getByText("Backend Java · Công ty A")).toBeVisible();
  await expect.poll(() => calls).toContain(`POST /cvs/${cvId}/ai-write ${JSON.stringify({ section: "SUMMARY", projectId: null, jobId })}`);
  await page.reload();
  await expect(picker).toContainText("Backend Java · Công ty A");
  await page.getByRole("button", { name: "AI viết giúp: Shop" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Viết", exact: true }).click();
  await expect.poll(() => calls).toContain(`POST /cvs/${cvId}/ai-write ${JSON.stringify({ section: "PROJECT", projectId, jobId })}`);
});
