import { test, expect, type Page } from "@playwright/test";
import { signIn, userId } from "./ut01-fixtures";

const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Authorization,Content-Type", "Access-Control-Allow-Methods": "*" };
const jobId = "a3000000-0000-0000-0000-000000000001", practiceId = "a3000000-0000-0000-0000-000000000002";
const job = { id: jobId, title: "Backend Java Developer", skills: [], company: { id: "c1", name: "Rikkei Soft", logoUrl: null } };

/** Giả lập ai-service: 5 câu, chấm 6 điểm mỗi câu; badFormat = AI trả sai JSON khi tạo câu hỏi. */
async function fixtures(page: Page, { badFormat = false } = {}) {
  await signIn(page);
  const calls: string[] = [];
  const questions = Array.from({ length: 5 }, (_, i) => ({
    id: `q${i + 1}`, order: i + 1, type: i < 3 ? "TECH" : "BEHAVIOR", question: `Câu hỏi số ${i + 1}?`,
    answer: null as string | null, score: null as number | null, feedback: null as string | null, suggestion: null as string | null,
  }));
  let status = "IN_PROGRESS", started = false;
  const practice = () => ({ id: practiceId, jobId, jobTitle: job.title, status, createdAt: "2026-12-10T02:00:00Z",
    overallScore: status === "DONE" ? 6 : null, summary: status === "DONE" ? "Điểm mạnh: kỹ thuật.\nĐiểm yếu: hành vi." : null, questions });
  await page.route("**/api/v1/**", route => {
    const request = route.request(), path = new URL(request.url()).pathname.replace("/api/v1", "");
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers: cors });
    const reply = (json: unknown, code = 200) => route.fulfill({ status: code, headers: cors, json });
    if (request.method() !== "GET") calls.push(`${request.method()} ${path}`);
    if (path === "/auth/me") return reply({ id: userId, role: "CANDIDATE", fullName: "An", email: "a@example.test", companyId: null, mustChangePassword: false });
    if (path === "/public/jobs") return reply({ items: [job], total: 1, page: 1, size: 50 });
    if (path === "/me/interview-practices" && request.method() === "POST") {
      if (badFormat) return reply({ code: "AI_BAD_FORMAT", message: "AI trả kết quả không đúng định dạng, vui lòng thử lại." }, 503);
      started = true;
      return reply(practice(), 201);
    }
    if (path === "/me/interview-practices") return reply(started ? [{ ...practice(), questions: [] }] : []);
    if (path === `/me/interview-practices/${practiceId}`) return reply(practice());
    const answered = path.match(/\/questions\/(q\d)\/answer$/);
    if (answered) {
      const q = questions.find(x => x.id === answered[1])!;
      Object.assign(q, { answer: JSON.parse(request.postData() ?? "{}").answer, score: 6, feedback: `Nhận xét ${q.order}`, suggestion: `Gợi ý ${q.order}` });
      return reply(q);
    }
    if (path === `/me/interview-practices/${practiceId}/finish`) { status = "DONE"; return reply(practice()); }
    return reply([]);
  });
  await page.goto("/candidate/interview-practice");
  return calls;
}

async function startPractice(page: Page) {
  await page.getByRole("combobox", { name: "Tin tuyển dụng" }).click();
  await page.getByRole("option", { name: /Backend Java Developer/ }).click();
  await page.getByRole("button", { name: "Bắt đầu luyện" }).click();
}

test("answers 5 questions one by one, then shows the result and history", async ({ page }) => {
  const calls = await fixtures(page);
  await startPractice(page);
  await expect(page).toHaveURL(new RegExp(`/candidate/interview-practice/${practiceId}$`));

  for (let i = 1; i <= 5; i++) {
    await expect(page.getByRole("heading", { name: `Câu hỏi số ${i}?` })).toBeVisible();
    const send = page.getByRole("button", { name: "Gửi" });
    await expect(send).toBeDisabled();
    await page.getByLabel("Câu trả lời của bạn").fill(`Trả lời câu ${i}`);
    await send.click();
    await expect(page.getByText("6/10")).toBeVisible();
    await expect(page.getByText(`Nhận xét ${i}`)).toBeVisible();
    await expect(page.getByText(`Gợi ý ${i}`)).toBeVisible();
    await page.getByRole("button", { name: i < 5 ? "Câu tiếp" : "Xem phần kết thúc" }).click();
  }
  await page.getByRole("button", { name: "Kết thúc và xem kết quả" }).click();
  await expect(page.getByRole("heading", { name: "Điểm trung bình: 6/10" })).toBeVisible();
  await expect(page.getByText("Điểm yếu: hành vi.")).toBeVisible();
  await expect(page.getByText("Trả lời câu 5")).toBeVisible();
  expect(calls.filter(c => c.endsWith("/answer"))).toHaveLength(5);
  expect(calls).toContain(`POST /me/interview-practices/${practiceId}/finish`);

  await page.getByRole("link", { name: "Luyện buổi khác" }).click();
  await expect(page.getByRole("link", { name: /Backend Java Developer.*6\/10.*Đã xong/ })).toBeVisible();
});

test("whitespace-only answer cannot be sent", async ({ page }) => {
  const calls = await fixtures(page);
  await startPractice(page);
  await page.getByLabel("Câu trả lời của bạn").fill("    ");
  await expect(page.getByRole("button", { name: "Gửi" })).toBeDisabled();
  expect(calls.filter(c => c.endsWith("/answer"))).toHaveLength(0);
});

test("bad AI format shows a friendly error", async ({ page }) => {
  await fixtures(page, { badFormat: true });
  await startPractice(page);
  await expect(page.locator("[data-slot=alert]")).toHaveText("AI trả kết quả không đúng định dạng, vui lòng thử lại.");
  await expect(page).toHaveURL(/\/candidate\/interview-practice$/);
});
