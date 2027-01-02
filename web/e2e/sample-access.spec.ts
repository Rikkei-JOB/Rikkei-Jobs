import { test, expect } from "@playwright/test";

import { fork } from "node:child_process";
import { once } from "node:events";

test("only the owner can reach the isolated business login and scenario", async ({ page }) => {
  test.setTimeout(360_000);
  page.on("response", r => {
    if (r.status() >= 400 && r.request().resourceType() === "script") {
      console.warn("Script unavailable", r.status(), new URL(r.url()).pathname);
    }
  });
  const child = fork("../scripts/sample-data/test/support/access.mjs", [], { execArgv: [] });
  const closed = once(child, "exit");
  try {
    const next = () => Promise.race([once(child, "message").then(([data]) => data),
      closed.then(() => { throw new Error("Edge fixture failed"); })]);
    const { origin, owner, password, business: SAMPLE_PASSWORD, hr } = await next();
    const other = await next();
    await page.goto(origin);
    const open = async (subject: string, secret: string) => {
      await page.getByLabel("Tài khoản kiểm thử").fill(subject);
      await page.getByLabel("Mật khẩu").fill(secret);
      await page.getByRole("button", { name: "Mở bản sao" }).click();
    };
    await open(other.owner, other.password);
    await expect(page).toHaveURL(origin + "/_sample");
    for (const path of ["/api/v1/auth/refresh", "/api/v1/auth/sso", "/lms-demo/login", "/api/v1/files/cv"]) {
      const status = await page.evaluate(async path => (await fetch(path, { headers: { "X-Owner": "tester-0" } })).status, path);
      expect(status).toBe(401);
    }
    await page.goto(origin);
    await open(owner, password);
    await expect(page).toHaveURL(origin + "/login");
    const status = await page.evaluate(async ({ email, password }) => {
      const post = (email: string) => fetch("/api/v1/auth/login", { method: "POST",
        headers: { "Content-Type": "application/json" }, body: JSON.stringify({ email, password }) });
      const wrong = (await post("other@example.test")).status;
      const login = await post(email);
      if (!login.ok) return { login: login.status };
      const { accessToken, user } = await login.json();
      const headers = { Authorization: "Bearer " + accessToken };
      localStorage.setItem("marker", "owner");
      return { wrong, role: user.role, id: user.id, me: (await fetch("/api/v1/auth/me", { headers })).status,
        admin: (await fetch("/api/v1/admin/users", { headers })).status,
        campus: (await fetch("/lms-demo/login")).status };
    }, { email: hr.email, password: SAMPLE_PASSWORD });
    expect(status).toEqual({ wrong: 403, role: "HR", id: hr.id, me: 200, admin: 403, campus: 200 });
    await page.goto(other.origin);
    await expect(page.getByLabel("Tài khoản kiểm thử")).toBeVisible();
    expect(await page.evaluate(() => localStorage.getItem("marker"))).toBeNull();
    expect(await page.context().cookies(other.origin)).toHaveLength(0);
    await open(other.owner, other.password);
    await expect(page).toHaveURL(other.origin + "/login");
    // Standalone Next renders the form before the client attaches click handlers.
    await expect(async () => {
      if (page.url() === other.origin + "/login") {
        await page.getByRole("button", { name: "Đăng nhập bằng LMS" }).click({ timeout: 2000 });
      }
      expect(new URL(page.url()).pathname).toBe("/lms-demo/login");
    }).toPass({ timeout: 30000 });
    await expect(page.locator("#account")).toBeVisible({ timeout: 15000 });
    await page.locator("#account").fill(other.candidate.lmsCode);
    await page.locator("#password").fill(other.business);
    await page.getByRole("button", { name: "Đăng nhập và tiếp tục" }).click();
    await expect.poll(() => page.evaluate(() => {
      const value = localStorage.getItem("rikkei-jobs-auth");
      return value && JSON.parse(value).state.user?.role;
    }).catch(() => null), { timeout: 30000 }).toBe("CANDIDATE");
  } finally {
    if (child.connected) child.disconnect();
    expect((await closed)[0]).toBe(0);
  }
});
