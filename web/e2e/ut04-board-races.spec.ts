import { test, expect, type Page } from "@playwright/test";

const statuses = ["SUBMITTED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"];
const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
};
function deferred() {
  let resolve!: () => void;
  const promise = new Promise<void>((done) => { resolve = done; });
  return { promise, resolve };
}

async function fixture(page: Page, uncertain = false) {
  const current: Record<string, string> = { a: "SUBMITTED", b: "SUBMITTED" };
  const pageRequested = deferred(), releasePage = deferred();
  const reconcileRequested = deferred(), releaseReconcile = deferred();
  const transitionRequested = deferred(), releaseTransition = deferred();
  let holdPage = false, pageError = false, holdReconcile = false, holdTransition = false;
  let failDetail = uncertain;
  const card = (id: string) => ({
    applicationId: id,
    candidateName: { a: "Nguyễn An", b: "Trần Bình", c: "Trang cũ" }[id],
    matchScore: 80,
    matchComputedAt: "2026-12-01T00:00:00Z",
    matchStale: false,
    appliedAt: "2026-11-20T00:00:00Z",
    nextInterviewAt: null,
  });
  const board = (requested: string | null = null, paginated = false) => ({
    jobId: "job", jobTitle: "Java Developer", companyId: "company",
    companyName: "Rikkei", readOnly: false, withdrawnCount: 0,
    matchDataAvailable: true,
    columns: (requested ? [requested] : statuses).map((status) => ({
      status,
      count: status === "SUBMITTED" ? 29 + Object.values(current).filter((s) => s === status).length : Object.values(current).filter((s) => s === status).length,
      hasMore: status === "SUBMITTED",
      nextCursor: status === "SUBMITTED" ? (paginated ? "stale-cursor" : "next") : null,
      items: paginated ? [card("c")] : Object.keys(current).filter((id) => current[id] === status).map(card),
    })),
  });
  await page.addInitScript(() => localStorage.setItem("rikkei-jobs-auth", JSON.stringify({
    state: { token: "board-token", user: { id: "hr", role: "HR", fullName: "HR A", companyId: "company", mustChangePassword: false } }, version: 0,
  })));
  await page.route("**/api/v1/**", async (route) => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname;
    const reply = (json: unknown, status = 200) => route.fulfill({ json, status, headers: cors });
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    if (path.endsWith("/auth/me")) return reply({ id: "hr", role: "HR", companyId: "company" });
    if (path.endsWith("/transition")) {
      const id = path.split("/").at(-2)!;
      if (holdTransition) {
        transitionRequested.resolve();
        await releaseTransition.promise;
      }
      current[id] = request.postDataJSON().toStatus;
      if (id === "a" && uncertain) return route.abort("failed");
      return reply({ status: current[id] });
    }
    if (path.endsWith("/applications/a") && failDetail) {
      failDetail = false;
      return route.abort("failed");
    }
    if (path.endsWith("/board/matches/refresh")) return reply({ processed: 2, total: 2, failedCount: 0, nextCursor: null, done: true });
    if (path.endsWith("/board")) {
      const requested = url.searchParams.get("status");
      const result = board(requested, url.searchParams.has("cursor"));
      if (requested && holdPage) {
        pageRequested.resolve();
        await releasePage.promise;
        return pageError ? reply({ message: "Lỗi trang cũ" }, 400) : reply(result);
      }
      if (!requested && holdReconcile) {
        reconcileRequested.resolve();
        await releaseReconcile.promise;
      }
      return reply(result);
    }
    return reply({ items: [], total: 0 });
  });
  return {
    holdPage(error = false) { holdPage = true; pageError = error; },
    pageRequested: pageRequested.promise,
    releasePage: releasePage.resolve,
    holdReconcile() { holdReconcile = true; },
    reconcileRequested: reconcileRequested.promise,
    releaseReconcile: releaseReconcile.resolve,
    holdTransition() { holdTransition = true; },
    transitionRequested: transitionRequested.promise,
    releaseTransition: releaseTransition.resolve,
  };
}
async function move(page: Page, name: string) {
  await page.getByLabel(`Chuyển bước ${name}`).click();
  await page.getByRole("option", { name: "Sàng lọc", exact: true }).click();
}

for (const action of ["move", "pagination", "refresh"] as const) {
  test(`uncertain transition recovery survives unrelated ${action}`, async ({ page }) => {
    const state = await fixture(page, true);
    await page.goto("/hr/jobs/job/board");
    await move(page, "Nguyễn An");
    const recovery = page.getByRole("button", { name: "Kiểm tra lại trạng thái" });
    await expect(recovery).toBeVisible();
    if (action === "move") {
      await move(page, "Trần Bình");
      await expect(page.getByLabel("Chuyển bước Trần Bình")).toBeVisible();
    } else if (action === "pagination") {
      await page.getByRole("button", { name: "Xem thêm Đã gửi" }).click();
      await expect(page.getByRole("button", { name: "Trang cũ", exact: true })).toBeVisible();
    } else {
      await page.getByRole("button", { name: "Cập nhật điểm toàn JD" }).click();
      await expect(page.getByRole("button", { name: "Cập nhật điểm toàn JD" })).toBeEnabled();
    }
    await expect(recovery).toBeVisible();
    await expect(page.getByLabel("Chuyển bước Nguyễn An")).toHaveCount(0);
    state.holdReconcile();
    await recovery.click();
    await state.reconcileRequested;
    await expect(page.getByLabel("Chuyển bước Nguyễn An")).toHaveCount(0);
    state.releaseReconcile();
    await expect(page.getByLabel("Chuyển bước Nguyễn An")).toBeVisible();
    await expect(recovery).toHaveCount(0);
  });
}

for (const action of ["move", "refresh"] as const) {
  for (const error of [false, true]) {
    test(`late pagination ${error ? "error" : "success"} cannot overwrite ${action} reconciliation`, async ({ page }) => {
      const state = await fixture(page);
      await page.goto("/hr/jobs/job/board");
      if (action === "move") {
        state.holdTransition();
        await move(page, "Nguyễn An");
        await state.transitionRequested;
      }
      state.holdPage(error);
      await page.getByRole("button", { name: "Xem thêm Đã gửi" }).click();
      await state.pageRequested;
      if (action === "move") {
        state.releaseTransition();
        await expect(page.getByLabel("Chuyển bước Nguyễn An")).toBeVisible();
      } else {
        await page.getByRole("button", { name: "Cập nhật điểm toàn JD" }).click();
        await expect(page.getByRole("button", { name: "Cập nhật điểm toàn JD" })).toBeEnabled();
      }
      const response = page.waitForResponse((r) => new URL(r.url()).searchParams.has("cursor"));
      state.releasePage();
      await (await response).finished();
      // Flush response handlers and the resulting React commit before negative assertions.
      await page.evaluate(() => new Promise<void>((done) => requestAnimationFrame(() => requestAnimationFrame(() => done()))));
      await expect(page.locator('[data-board-column="SUBMITTED"] h2 strong')).toHaveText(action === "move" ? "30" : "31");
      await expect(page.getByRole("button", { name: "Trang cũ", exact: true })).toHaveCount(0);
      await expect(page.getByText("Lỗi trang cũ", { exact: true })).toHaveCount(0);
      await expect(page.getByRole("button", { name: "Xem thêm Đã gửi" })).toBeEnabled();
    });
  }
}
