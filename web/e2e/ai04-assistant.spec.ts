import { createServer } from "node:http";
import type { AddressInfo } from "node:net";
import { test, expect, type Page } from "@playwright/test";
import { signIn, userId } from "./ut01-fixtures";

const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "*" };
const jobId = "a4000000-0000-0000-0000-000000000001", practiceId = "a4000000-0000-0000-0000-000000000002";
const job = { id: jobId, title: "Backend Java Developer", skills: [], company: { id: "c1", name: "Rikkei Soft", logoUrl: null } };
const event = (name: string, data: unknown) => `event: ${name}\ndata: ${JSON.stringify(data)}\n\n`;

interface Message { id: string; role: string; content: string; tokens: null; createdAt: null; questionId: string | null }
interface Options {
  /** quota: 429; cut: mất kết nối giữa chừng, máy chủ chưa lưu; hold: gửi một đoạn rồi im (máy chủ thật, để thử nút Dừng). */
  send?: "ok" | "quota" | "cut" | "hold";
  answer?: string;
}

/** Giả lập ai-service, giữ hội thoại trong bộ nhớ nên tải lại trang vẫn đọc được. */
async function fixtures(page: Page, options: Options = {}) {
  await signIn(page);
  const state = { send: "ok" as Options["send"], answer: "Bạn nên học **Spring Boot**.\n\n- Java Core\n- SQL", used: 0, ...options };
  const conversations: Record<string, unknown>[] = [];
  const messages: Record<string, Message[]> = {};
  const sent: Record<string, unknown>[] = [];
  let holdUrl = "", practice = "IN_PROGRESS", serial = 0;
  const message = (role: string, content: string, questionId: string | null = null): Message =>
    ({ id: String(++serial), role, content, tokens: null, createdAt: null, questionId });
  const closed = new Promise<void>(resolve => {
    if (state.send !== "hold") return;
    const server = createServer((_, response) => {
      response.writeHead(200, { ...cors, "Content-Type": "text/event-stream" });
      response.write(event("delta", { text: "Phần đầu câu trả lời" }));
      response.on("close", () => { server.close(); resolve(); });
    }).listen(0, "127.0.0.1", () => { holdUrl = `http://127.0.0.1:${(server.address() as AddressInfo).port}/`; });
  });

  await page.route("**/api/v1/**", route => {
    const request = route.request(), path = new URL(request.url()).pathname.replace("/api/v1", ""), post = request.method() === "POST";
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const reply = (json: unknown, code = 200) => route.fulfill({ status: code, headers: cors, json });
    if (path === "/auth/me") return reply({ id: userId, role: "CANDIDATE", fullName: "An", email: "a@example.test", companyId: null, mustChangePassword: false });
    if (path === "/ai/status") return reply({ enabled: true, message: "", dailyLimit: 30, remainingToday: state.send === "quota" ? 0 : 30 - state.used, resetAt: "2026-12-17T17:00:00Z" });
    if (path === "/public/jobs") return reply({ items: [job], total: 1, page: 1, size: 50 });
    if (path === `/me/interview-practices/${practiceId}/finish`) {
      practice = "DONE";
      messages.c1.push(message("ASSISTANT", "**Điểm trung bình: 7/10**"));
      return reply({ id: practiceId, status: practice, questions: [] });
    }
    if (path === `/me/interview-practices/${practiceId}`) return reply({ id: practiceId, status: practice, questions: [] });
    if (path === "/me/conversations" && post) {
      const { mode } = request.postDataJSON(), interview = mode === "INTERVIEW", id = `c${conversations.length + 1}`;
      const created = { id, title: interview ? job.title : "Cuộc trò chuyện mới", mode, jobId: interview ? jobId : null, practiceId: interview ? practiceId : null, createdAt: "2026-12-17T02:00:00Z" };
      conversations.unshift(created);
      messages[id] = interview ? [message("ASSISTANT", "Câu hỏi 1?", "q1")] : [];
      return reply(created, 201);
    }
    if (path === "/me/conversations") return reply(conversations);
    const restarted = path.match(/^\/me\/conversations\/(\w+)\/restart$/)?.[1];
    if (restarted) {
      if (state.send === "quota") return reply({ code: "RATE_LIMITED", message: "Bạn đã dùng hết 30 lượt AI hôm nay." }, 429);
      messages[restarted] = [message("ASSISTANT", "Câu hỏi mới?", "q2")];
      return reply(conversations.find(c => c.id === restarted));
    }
    const id = path.match(/^\/me\/conversations\/(\w+)\/messages$/)?.[1];
    if (!id) return reply([]);
    if (!messages[id]) return reply({ code: "NOT_FOUND", message: "Không tìm thấy hội thoại." }, 404);
    if (!post) return reply(messages[id]);

    const body = request.postDataJSON();
    sent.push(body);
    const stream = (...events: string[]) => route.fulfill({ headers: { ...cors, "Content-Type": "text/event-stream" }, body: events.join("") });
    if (state.send === "quota") return reply({ code: "RATE_LIMITED", message: "Bạn đã dùng hết 30 lượt AI hôm nay. Lượt mới có từ 00:00 ngày 18/12/2026.", errors: { resetAt: "2026-12-17T17:00:00Z" } }, 429);
    if (state.send === "hold") return route.continue({ url: holdUrl });
    if (state.send === "cut") return stream(event("delta", { text: "Dở dang" }));
    state.used++;
    const answer = body.questionId ? "Điểm: 7/10" : state.answer;
    messages[id].push(message("USER", body.content), message("ASSISTANT", answer));
    return stream(event("delta", { text: answer.slice(0, 8) }), event("delta", { text: answer.slice(8) }), event("done", messages[id].at(-1)));
  });
  return { state, sent, closed };
}

const input = (page: Page) => page.getByLabel("Câu hỏi của bạn");
const log = (page: Page) => page.getByRole("log");

test("asks a suggested question, renders markdown safely and keeps the conversation after reload", async ({ page }) => {
  const { sent } = await fixtures(page, { answer: "Bạn nên học **Spring Boot**.\n\n- Java Core\n- SQL\n\n[Tài liệu](https://spring.io) ![x](https://evil.test/a.png) <img src=x> [xấu](javascript:alert(1))" });
  await page.goto("/candidate/assistant");
  await expect(page.getByText("Còn 30/30 lượt AI hôm nay")).toBeVisible();
  await page.getByRole("button", { name: "Mình nên học gì để làm Java Backend?" }).click();

  await expect(page).toHaveURL(/chat=c1/);
  for (const reload of [false, true]) {
    if (reload) await page.reload();
    await expect(log(page).getByText("Mình nên học gì để làm Java Backend?")).toBeVisible();
    await expect(log(page).locator("strong")).toHaveText("Spring Boot");
    await expect(log(page).getByRole("listitem")).toHaveText(["Java Core", "SQL"]);
    await expect(log(page).getByRole("link", { name: "Tài liệu" })).toHaveAttribute("rel", "noopener noreferrer");
    await expect(log(page).locator("img")).toHaveCount(0);
    await expect(log(page).locator("a[href^=javascript]")).toHaveCount(0);
    await expect(page.getByText("Còn 29/30 lượt AI hôm nay")).toBeVisible();
  }
  await expect(page.getByRole("navigation", { name: "Hội thoại" }).locator("li a")).toHaveAttribute("aria-current", "page");
  expect(sent).toEqual([{ content: "Mình nên học gì để làm Java Backend?" }]);
});

test("Enter sends, Shift+Enter adds a line, blank text is not sent", async ({ page }) => {
  const { sent } = await fixtures(page);
  await page.goto("/candidate/assistant");
  await input(page).fill("   ");
  await input(page).press("Enter");
  await expect(page.getByRole("button", { name: "Gửi" })).toBeDisabled();
  await input(page).fill("Dòng 1");
  await input(page).press("Shift+Enter");
  await input(page).pressSequentially("Dòng 2");
  await input(page).press("Enter");
  await expect(log(page).locator("strong")).toBeVisible();
  expect(sent).toEqual([{ content: "Dòng 1\nDòng 2" }]);
});

test("stop closes the connection and keeps the received part", async ({ page }) => {
  const { closed } = await fixtures(page, { send: "hold" });
  await page.goto("/candidate/assistant");
  await input(page).fill("Học gì?");
  await page.getByRole("button", { name: "Gửi" }).click();
  await expect(log(page).getByText("Phần đầu câu trả lời")).toBeVisible();
  await page.getByRole("button", { name: "Dừng" }).click();
  await closed;
  await expect(page.getByRole("button", { name: "Gửi" })).toBeVisible();
});

test("out of quota shows when new turns arrive and keeps the question", async ({ page }) => {
  await fixtures(page, { send: "quota" });
  await page.goto("/candidate/assistant");
  await expect(page.getByText(/Hết lượt AI hôm nay, có lượt mới lúc/)).toBeVisible();
  await input(page).fill("Câu thứ 31");
  await page.getByRole("button", { name: "Gửi" }).click();
  await expect(page.locator("[data-slot=alert]")).toContainText("Lượt mới có từ 00:00 ngày 18/12/2026");
  await expect(input(page)).toHaveValue("Câu thứ 31");
});

test("a lost connection can be resent into the same conversation", async ({ page }) => {
  const { state } = await fixtures(page, { send: "cut" });
  await page.goto("/candidate/assistant");
  await input(page).fill("Học gì?");
  await page.getByRole("button", { name: "Gửi" }).click();
  await expect(page.locator("[data-slot=alert]")).toContainText("Không kết nối được máy chủ");
  await expect(input(page)).toHaveValue("Học gì?");
  state.send = "ok";
  await page.getByRole("button", { name: "Gửi" }).click();
  await expect(page).toHaveURL(/chat=c1$/);
  await expect(page.getByRole("navigation", { name: "Hội thoại" }).locator("li")).toHaveCount(1);
});

test("another person's conversation shows not found", async ({ page }) => {
  await fixtures(page);
  await page.goto("/candidate/assistant?chat=other");
  await expect(page.locator("[data-slot=alert]")).toContainText("Không tìm thấy hội thoại.");
  await expect(input(page)).toHaveCount(0);
});

test("interview: picks a job, answers in the chat, then asks for the summary", async ({ page }) => {
  const { sent } = await fixtures(page);
  await page.goto("/candidate/assistant");
  await page.getByRole("tab", { name: "Luyện phỏng vấn" }).click();
  await page.getByRole("combobox", { name: "Tin tuyển dụng" }).click();
  await page.getByRole("option", { name: /Backend Java Developer/ }).click();
  await page.getByRole("button", { name: "Bắt đầu luyện" }).click();
  await expect(page).toHaveURL(/tab=interview&chat=c1/);
  await expect(log(page).getByText("Câu hỏi 1?")).toBeVisible();

  await page.getByLabel("Câu trả lời của bạn").fill("Mình dùng index.");
  await page.getByRole("button", { name: "Gửi" }).click();
  await expect(log(page).getByText("Điểm: 7/10")).toBeVisible();
  expect(sent).toEqual([{ content: "Mình dùng index.", questionId: "q1" }]);

  await page.getByRole("button", { name: "Xem tổng kết" }).click();
  await expect(log(page).getByText("Điểm trung bình: 7/10")).toBeVisible();
  await expect(page.getByRole("button", { name: "Xem tổng kết" })).toHaveCount(0);
});

test("interview: restarting asks first, then replaces the unfinished session", async ({ page }) => {
  const { state } = await fixtures(page);
  await page.goto("/candidate/assistant?tab=interview");
  await page.getByRole("combobox", { name: "Tin tuyển dụng" }).click();
  await page.getByRole("option", { name: /Backend Java Developer/ }).click();
  await page.getByRole("button", { name: "Bắt đầu luyện" }).click();
  await expect(log(page).getByText("Câu hỏi 1?")).toBeVisible();

  const restart = page.getByRole("button", { name: "Luyện lại từ đầu" });
  await restart.click();
  await page.getByRole("dialog").getByRole("button", { name: "Huỷ" }).click();
  await expect(log(page).getByText("Câu hỏi 1?")).toBeVisible();

  state.send = "quota";
  await restart.click();
  await page.getByRole("dialog").getByRole("button", { name: "Luyện lại" }).click();
  await expect(page.locator("[data-slot=alert]")).toContainText("Bạn đã dùng hết 30 lượt");
  await expect(log(page).getByText("Câu hỏi 1?")).toBeVisible();

  state.send = "ok";
  await restart.click();
  await page.getByRole("dialog").getByRole("button", { name: "Luyện lại" }).click();
  await expect(log(page).getByText("Câu hỏi mới?")).toBeVisible();
  await expect(log(page).getByText("Câu hỏi 1?")).toHaveCount(0);
  await expect(page).toHaveURL(/chat=c1/);
});

for (const width of [360, 834, 1440]) {
  test(`no horizontal overflow at ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 900 });
    await fixtures(page, { answer: `${"dài".repeat(120)}\n\n\`\`\`\n${"code ".repeat(80)}\n\`\`\`` });
    await page.goto("/candidate/assistant");
    await input(page).fill("Học gì?");
    await page.getByRole("button", { name: "Gửi" }).click();
    await expect(log(page).locator("pre")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0);
    // Trang có thể cắt phần tràn nên đo thêm chính khung chat.
    // Khi chuyển từ bản xem trước sang hội thoại đã lưu, vùng log có thể được mount lại.
    const bounds = await log(page).evaluate(element => {
      const rect = element.getBoundingClientRect();
      return { width: rect.width, right: rect.right, overflow: element.scrollWidth - element.clientWidth };
    });
    expect(bounds.width).toBeGreaterThan(0);
    expect(bounds.right).toBeLessThanOrEqual(width);
    expect(bounds.overflow).toBeLessThanOrEqual(0);
  });
}
