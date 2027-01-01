import { execFileSync } from "node:child_process";
import { test, expect, type Page } from "@playwright/test";

const port = execFileSync("docker", [
  "ps", "--filter", "label=com.docker.compose.project=jobs-sample-" + process.env.SAMPLE_FIXTURE_ID,
  "--filter", "label=com.docker.compose.service=api-gateway", "--format", "{{.Ports}}",
], { encoding: "utf8", timeout: 10000, windowsHide: true }).trim();
if (port !== process.env.SAMPLE_GATEWAY?.slice(7) + "->8080/tcp" || !/^127\.0\.0\.1:\d+->8080\/tcp$/.test(port)) {
  throw new Error("Unknown sample gateway");
}
const api = "http://" + port.split("->")[0] + "/api/v1";
type Fixture = { id: string; email: string; lmsCode: string; offerRequest: object };
const data: Record<string, Fixture> = JSON.parse(process.env.SAMPLE_ACCOUNTS!);
const demo = (kind: string, number = 1) => data[`demo/${kind}/000${number}`];
test.setTimeout(150_000);
test.use({ actionTimeout: 45_000, navigationTimeout: 90_000 });

async function signIn(page: Page, role: string, number = 1) {
  const account = role === "staff" ? data["shared/staff/0001"] : demo(role, number);
  const post = async (path: string, body: object) => {
    const response = await page.request.post(api + "/auth/" + path, { data: body, headers: { "X-Web-Session": "1" } });
    expect(response.status()).toBe(200);
    return response.json();
  };
  const { accessToken, user } = role === "hr"
    ? await post("login", { email: account.email, password: process.env.SAMPLE_HR_PASSWORD })
    : await post("sso", await post("dev/sso-ticket", { lmsUserId: role === "admin" ? "lms-ad-001" : account.lmsCode }));
  expect(accessToken?.startsWith("web-")).toBe(true);
  expect(user.role).toBe(role.toUpperCase());
  if (account) expect(user.id).toBe(account.id);
  await page.addInitScript(state => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({ state, version: 2 })),
    { reference: accessToken, user });
  await page.goto(role === "candidate" ? "/" : "/" + role);
  await expect(page.locator("main").first()).toBeVisible({ timeout: 45_000 });
  if (role === "candidate") await expect(page.getByRole("button", { name: /^Thông báo,/ }).first()).toBeVisible();
  else await expect(page).toHaveURL(new RegExp("/" + role + "(/|$)"));
  return user.companyId;
}

for (const role of ["admin", "mentor", "staff", "hr"]) {
  test(role + " workspace", async ({ page }) => signIn(page, role));
}

test("candidate notifications and saved job survive reload", async ({ page }) => {
  await signIn(page, "candidate");
  await page.getByRole("button", { name: /^Thông báo,/ }).first().click();
  const panel = page.getByRole("dialog", { name: "Thông báo" });
  await expect(panel.getByText("Cập nhật trạng thái ứng tuyển").first()).toBeVisible({ timeout: 30_000 });
  await page.goto("/jobs/" + demo("job").id);
  const detail = page.locator(".jb-actions");
  await detail.getByRole("button", { name: /^Lưu / }).first().click();
  const savedCard = detail.getByRole("button", { name: /^Bỏ lưu / }).first();
  await expect(savedCard).toBeVisible();
  await page.reload();
  await expect(savedCard).toBeVisible();
});

async function call(page: Page, path: string, body?: object, status = 200) {
  const response = await page.evaluate(async ({ url, body }) => {
    const { reference } = JSON.parse(localStorage.getItem("rikkei-jobs-auth")!).state;
    const result = await fetch(url, {
      credentials: "include", method: body ? "POST" : "GET", body: JSON.stringify(body),
      headers: { "Content-Type": "application/json", Authorization: "Bearer " + reference },
    });
    return { status: result.status, data: result.ok ? await result.json() : null };
  }, { url: api + path, body });
  expect(response.status, path).toBe(status);
  return response.data;
}

test("HR sees both public sources and no private profile", async ({ page }) => {
  await signIn(page, "hr");
  const mix = JSON.parse(process.env.SAMPLE_MIX!);
  const result = await call(page, "/jobs/" + demo("job").id + "/candidates?q=" + mix.q);
  expect(result.items.map((i: { userId: string }) => i.userId).sort()).toEqual([mix.sample, mix.existing].sort());
});

test("UT-OFFER-01 and UT-OFFER-02", async ({ page, browser }) => {
  const firstCompany = await signIn(page, "hr");
  const path = (n: number) => "/recruitment/applications/" + demo("application", n).id + "/offer";
  const sent = await call(page, path(1), demo("application").offerRequest, 201);
  const candidate = await browser.newPage({ baseURL: process.env.SAMPLE_BASE_URL });
  try {
    await signIn(candidate, "candidate");
    const accepted = await call(candidate, "/recruitment/me/offers/" + sent.id + "/accept", {});
    expect(accepted.status).toBe("ACCEPTED");
  } finally {
    await candidate.close();
  }
  await call(page, path(1) + "/confirm-onboard", {}, 409);
  // JD 0002 belongs to a second company in full and the same one in compact.
  const secondHr = await browser.newPage({ baseURL: process.env.SAMPLE_BASE_URL });
  try {
    const secondCompany = await signIn(secondHr, "hr", 2);
    if (firstCompany !== secondCompany) await call(page, path(2) + "/confirm-onboard", {}, 404);
    const confirm = () => call(secondHr, path(2) + "/confirm-onboard", {});
    const first = await confirm();
    const second = await confirm();
    expect(second.id).toEqual(first.id);
    expect(Date.parse(second.confirmedAt)).toEqual(Date.parse(first.confirmedAt));
  } finally {
    await secondHr.close();
  }
});
