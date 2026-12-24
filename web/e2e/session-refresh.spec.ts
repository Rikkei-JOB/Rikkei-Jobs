import { expect, test } from "@playwright/test";
import { application, userId } from "./ut01-fixtures";

const reference = "web-30000000-0000-4000-8000-000000000001";
const user = { id: userId, fullName: "Test", role: "CANDIDATE", email: "session@example.test", mustChangePassword: false };

for (const expired of [false, true]) {
  test(expired ? "expired refresh redirects to login" : "parallel 401s share one refresh and retry", async ({ page, baseURL }) => {
    test.setTimeout(90000);
    await page.addInitScript(({ reference, user }) => {
      if (location.pathname.startsWith("/candidate/")) {
        localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state: { reference, user }, version: 0 }));
      }
    }, { reference, user });

    let refreshed = false;
    let rotations = 0;
    const seen = new Set<string>();
    const retried = new Set<string>();
    const headers = {
      "Access-Control-Allow-Origin": new URL(baseURL!).origin,
      "Access-Control-Allow-Credentials": "true",
      "Access-Control-Allow-Headers": "Authorization,Content-Type,X-Web-Session,Cache-Control,Pragma",
      "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
    };
    await page.route("**/api/v1/**", async route => {
      const request = route.request();
      const path = new URL(request.url()).pathname;
      if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers });
      if (path.endsWith("/auth/refresh")) {
        rotations++;
        expect(request.headers().authorization).toBe("Bearer " + reference);
        if (expired) return route.fulfill({ status: 401, headers, json: {} });
        await expect.poll(() => seen.size).toBeGreaterThanOrEqual(2);
        refreshed = true;
        return route.fulfill({ headers, json: { accessToken: reference } });
      }
      if (path.endsWith("/auth/me") || path.endsWith("/me/applications")) {
        if (!refreshed) {
          seen.add(path);
          return route.fulfill({ status: 401, headers, json: {} });
        }
        retried.add(path);
        return route.fulfill({ headers, json: path.endsWith("/auth/me") ? user :
          { items: [application], total: 1, page: 1, size: 20 } });
      }
      return route.fulfill({ headers, json: {} });
    });
    await page.goto("/candidate/applications");
    if (expired) {
      await expect(page).toHaveURL(/\/login/, { timeout: 30000 });
    } else {
      await expect.poll(() => retried.size, { timeout: 30000 }).toBe(2);
      expect(rotations).toBe(1);
      await expect(page).toHaveURL(/candidate\/applications/);
    }
    expect(rotations).toBeGreaterThan(0);
  });
}
