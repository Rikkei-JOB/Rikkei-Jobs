import { expect, type Browser, type Page } from "@playwright/test";
import { execFileSync, fork } from "node:child_process";
import { on, once } from "node:events";
import { join } from "node:path";
import { get } from "node:http";

type Fixture = {
  origin: string; owner: string; password: string; business: string;
  hr: string; candidate: string; id: string; offerRequest: object;
};

class Session {
  private offer = "";
  constructor(private page: Page, private data: Fixture) {}
  get sendOffer() { return this.page.getByRole("button", { name: "Gửi offer", exact: true }); }
  get pendingOffer() { return this.page.getByRole("button", { name: "Thu hồi offer" }); }

  private async post(path: string, body: object, expected = 200) {
    const status = await this.page.evaluate(async ({ path, body }) => {
      const key = "rikkei-jobs-auth";
      const reference = JSON.parse(localStorage.getItem(key) ?? "{}").state?.reference;
      const response = await fetch(path, { method: "POST", body: JSON.stringify(body),
        headers: { "Content-Type": "application/json", ...(reference ? { Authorization: "Bearer " + reference } : {}) } });
      if (!response.ok) return { status: response.status };
      const result = await response.json();
      if (result.accessToken) {
        const state = { reference: result.accessToken, user: result.user };
        localStorage.setItem(key, JSON.stringify({ state, version: 2 }));
      }
      return { status: response.status, id: result.id, outcome: result.status, callback: result.callback };
    }, { path, body });
    expect(status.status, path).toBe(expected);
    return status;
  }

  async open(next?: Fixture) {
    if (next) {
      const context = this.page.context();
      const old = (await context.cookies(this.data.origin)).find(c => c.name === "sample-local")!;
      const target = new URL(next.origin);
      // The locked form has connect-src disabled. Replay the old cookie and
      // reference directly against the new edge, then check the locked form.
      const reference = await this.page.evaluate(() =>
        JSON.parse(localStorage.getItem("rikkei-jobs-auth")!).state.reference);
      const status = await new Promise<number | undefined>((resolve, reject) => {
        get({ hostname: "127.0.0.1", port: target.port, path: "/api/v1/auth/me",
          headers: { Host: target.host, Origin: next.origin, Cookie: old.name + "=" + old.value,
            Authorization: "Bearer " + reference } }, response => {
          response.resume();
          resolve(response.statusCode);
        }).on("error", reject);
      });
      expect(status).toBe(401);
      await context.addCookies([{ ...old, domain: target.hostname }]);
      this.data = next;
    }
    const { origin, owner, password, hr, business } = this.data;
    await this.page.goto(origin);
    await expect(this.page.getByLabel("Tài khoản kiểm thử")).toBeVisible();
    await this.page.getByLabel("Tài khoản kiểm thử").fill(owner);
    await this.page.getByLabel("Mật khẩu").fill(password);
    await this.page.getByRole("button", { name: "Mở bản sao" }).click();
    await expect(this.page).toHaveURL(origin + "/login");
    await this.post("/api/v1/auth/login", { email: hr, password: business });
    await this.refresh();
    await expect(this.sendOffer).toBeVisible({ timeout: 30_000 });
  }

  async refresh() {
    await this.page.goto(this.data.origin + "/hr/recruitment/" + this.data.id + "?tab=offer");
    await expect(this.page.getByRole("heading", { name: "Offer", exact: true })).toBeVisible({ timeout: 30_000 });
  }

  async send() {
    this.offer = (await this.post("/api/v1/recruitment/applications/" + this.data.id + "/offer",
      this.data.offerRequest, 201)).id;
    await this.refresh();
    await expect(this.pendingOffer).toBeVisible();
  }

  async accept() {
    const { callback } = await this.post("/lms-demo/authorize", { state: crypto.randomUUID().replaceAll("-", ""),
      account: this.data.candidate, password: this.data.business, remember: false });
    await this.post("/api/v1/auth/sso", { ticket: new URLSearchParams(new URL(callback).hash.slice(1)).get("ticket") });
    const result = await this.post("/api/v1/recruitment/me/offers/" + this.offer + "/accept", {});
    expect(result.outcome).toBe("ACCEPTED");
  }
}

async function sharedReport(page: Page) {
  const port = execFileSync("docker", ["ps", "--filter", "label=com.docker.compose.project=jobs-sample-" +
    process.env.SAMPLE_FIXTURE_ID, "--filter", "label=com.docker.compose.service=api-gateway",
    "--format", "{{.Ports}}"], { encoding: "utf8" }).trim();
  if (!/^127\.0\.0\.1:\d+->8080\/tcp$/.test(port)) throw new Error("Unknown shared gateway");
  const api = "http://" + port.split("->")[0] + "/api/v1";
  await page.goto("/login");
  const login = await page.request.post(api + "/auth/login", { headers: { "X-Web-Session": "1" },
    data: { email: process.env.SAMPLE_HR_EMAIL, password: process.env.SAMPLE_HR_PASSWORD } });
  expect(login.status()).toBe(200);
  const { accessToken } = await login.json();
  const anchor = process.env.SAMPLE_ANCHOR!;
  const from = Number(anchor.slice(0, 4)) - 1 + "-01-01";
  return async () => {
    const response = await page.request.get(api + "/reports/recruitment?from=" + from + "&to=" + anchor,
      { headers: { Authorization: "Bearer " + accessToken } });
    expect(response.status()).toBe(200);
    const { totals } = await response.json();
    expect(totals.applications).toBe(Number(process.env.SAMPLE_TOTAL));
    return totals;
  };
}

type Sessions = { a: Session; b: Session; resetA(): Promise<() => Promise<void>>; cleanA(): Promise<void> };
export async function independentSessions(browser: Browser, page: Page, run: (sessions: Sessions) => Promise<void>) {
  const report = await sharedReport(page);
  const baseline = await report();
  const child = fork(join(__dirname, "../../../scripts/sample-data/test/support/independent.mjs"), [], { execArgv: [] });
  const closed = once(child, "exit");
  const messages = on(child, "message", { close: ["exit"] });
  const next = async () => {
    const message = await messages.next();
    if (message.done) throw new Error("Fixture stopped");
    return message.value[0];
  };
  const left = await browser.newPage();
  const right = await browser.newPage();
  try {
    const [first, second] = await next();
    const a = new Session(left, first);
    const b = new Session(right, second);
    await a.open();
    await b.open();
    await run({ a, b, async resetA() {
      child.send("reset");
      expect(await next()).toBe("rebuilding");
      expect(await report()).toEqual(baseline);
      return async () => a.open(await next());
    }, async cleanA() {
      child.send("clean");
      expect(await next()).toBe("cleaned");
    } });
    expect(await report()).toEqual(baseline);
  } finally {
    if (child.connected) child.disconnect();
    await Promise.all([left.close(), right.close()]);
    expect((await closed)[0]).toBe(0);
  }
}
