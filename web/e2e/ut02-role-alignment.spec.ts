import { test, expect, type Page } from "@playwright/test";
import { mkdirSync } from "node:fs";
import { resolve } from "node:path";

const id = "20000000-0000-0000-0000-000000000020";
const now = "2026-11-17T00:00:00Z";
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "GET,PUT,OPTIONS" };

async function signIn(page: Page, role: "ADMIN") {
  await page.addInitScript(user => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { token: "test-token", user }, version: 0 })),
    { id: `${role.toLowerCase()}-user`, fullName: role, email: `${role.toLowerCase()}@example.test`, role, companyId: null, mustChangePassword: false });
}

test("ADMIN xem đơn và số điện thoại nhưng không có thao tác chỉnh sửa", async ({ page }) => {
  await signIn(page, "ADMIN");
  await page.route("**/api/v1/**", route => {
    if (route.request().method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const path = new URL(route.request().url()).pathname;
    if (path.endsWith("/auth/me")) return route.fulfill({ headers: cors, json: { id: "admin-user", role: "ADMIN" } });
    if (path.endsWith("/staff/applications")) return route.fulfill({ headers: cors, json: { items: [{ id, jobId: "job", jobTitle: "Java Developer", companyId: "company", companyName: "Công ty A", userId: "candidate", candidateName: "Ứng viên A", status: "INTERVIEW", createdAt: now, updatedAt: now }], total: 1, page: 1, size: 20 } });
    if (path.endsWith(`/applications/${id}`)) return route.fulfill({ headers: cors, json: { id, jobId: "job", jobTitle: "Java Developer", companyId: "company", companyName: "Công ty A", status: "INTERVIEW", createdAt: now, updatedAt: now, candidate: { userId: "candidate", fullName: "Ứng viên A", email: "a@example.test", phone: "0912345678" }, cvId: "cv", cvSnapshotUrl: "cv", coverLetter: null, match: null, rounds: [], roundRevisions: [], history: [], allowedTransitions: [] } });
    return route.fulfill({ headers: cors, json: {} });
  });
  await page.goto("/admin/applications");
  await page.getByRole("link", { name: /Ứng viên A/ }).click();
  await expect(page.getByText("0912345678")).toBeVisible();
  await expect(page.getByRole("button", { name: "Tải CV đã nộp" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Thêm vòng" })).toHaveCount(0);
  await expect(page.getByRole("heading", { name: "Chuyển bước" })).toHaveCount(0);
  mkdirSync(resolve(__dirname, "../../docs/screenshots/UT-02"), { recursive: true });
  await page.screenshot({ path: resolve(__dirname, "../../docs/screenshots/UT-02/ut02-admin-detail.png"), fullPage: true });
});
