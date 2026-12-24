import { refreshSession, generation } from "./refresh-session";
import { env } from "@/config/env";
import { useAuthStore } from "@/hooks/use-auth-store";
import type { ApiErrorBody } from "@/interface/auth";
import { api, ApiError, handleSessionError, NETWORK_MESSAGE } from "@/services/api";

/** AI-04: trợ lý (ai-service /me/conversations). */
export type ChatMode = "CAREER" | "INTERVIEW";

/** jobId, practiceId chỉ có khi mode = INTERVIEW. */
export interface Conversation {
  id: string;
  title: string;
  mode: ChatMode;
  jobId: string | null;
  practiceId: string | null;
  createdAt: string;
}

/** content của trợ lý là markdown. questionId: tin là câu hỏi phỏng vấn đang chờ trả lời. */
export interface ChatMessage {
  id: string;
  role: "USER" | "ASSISTANT";
  content: string;
  tokens: number | null;
  createdAt: string | null;
  questionId: string | null;
}

const BASE = "/me/conversations";

export const chatService = {
  list: async () => (await api.get<Conversation[]>(BASE)).data,
  // Chế độ INTERVIEW chờ AI soạn câu hỏi, có thể hỏi lại một lần nên lâu hơn 15 giây mặc định.
  create: async (body: { mode: ChatMode; jobId?: string }) => (await api.post<Conversation>(BASE, body, { timeout: 60_000 })).data,
  /** Bỏ các câu đã trả lời của buổi đang dở, AI hỏi 5 câu mới. */
  restart: async (id: string) => (await api.post<Conversation>(`${BASE}/${id}/restart`, undefined, { timeout: 60_000 })).data,
  messages: async (id: string) => (await api.get<ChatMessage[]>(`${BASE}/${id}/messages`)).data,

  /**
   * Gửi tin và nhận câu trả lời dần qua SSE. Dùng fetch vì axios trên trình duyệt chỉ trả body khi đã nhận đủ.
   * Xong khi có event done; lỗi ném ApiError; signal bị huỷ thì ném AbortError.
   */
  send: async (id: string, body: { content: string; questionId?: string }, signal: AbortSignal, onDelta: (text: string) => void) => {
    const token = useAuthStore.getState().token;
    const before = generation();
    const authorization = `Bearer ${token}`;
    let response: Response;
    try {
      const send = () => fetch(`${env.apiUrl}${BASE}/${id}/messages`, {
        method: "POST", credentials: token?.startsWith("web-") ? "include" : "same-origin",
        headers: { "Content-Type": "application/json", Accept: "text/event-stream, application/json", Authorization: authorization },
        body: JSON.stringify(body),
        signal,
      });
      response = await send();
      if (response.status === 401 && token?.startsWith("web-") && !signal.aborted) {
        const status = await refreshSession(token, before);
        if (status === 200 && useAuthStore.getState().token === token) response = await send();
        else if (status !== 401 && status !== 403) throw new ApiError(status, "REFRESH_UNAVAILABLE", NETWORK_MESSAGE);
      }
    } catch (error) {
      throw signal.aborted || error instanceof ApiError ? error : new ApiError(0, "NETWORK_ERROR", NETWORK_MESSAGE);
    }
    if (!response.ok || !response.body) {
      const data = (await response.json().catch(() => undefined)) as ApiErrorBody | undefined;
      const error = new ApiError(response.status, data?.code, data?.message ?? "Đã có lỗi xảy ra. Vui lòng thử lại.", data?.errors);
      handleSessionError(error, authorization);
      throw error;
    }

    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    let buffer = "";
    try {
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        buffer += value;
        // Mỗi event kết thúc bằng dòng trống; phần dở giữ lại cho lần đọc sau.
        const events = buffer.split("\n\n");
        buffer = events.pop() ?? "";
        for (const event of events) {
          const name = /^event: ?(.+)$/m.exec(event)?.[1];
          const data = JSON.parse(/^data: ?(.+)$/m.exec(event)?.[1] ?? "{}");
          if (name === "delta") onDelta(data.text);
          else if (name === "error") throw new ApiError(503, data.code, data.message);
          else if (name === "done") return;
        }
      }
    } catch (error) {
      if (signal.aborted || error instanceof ApiError) throw error;
    }
    // Hết stream mà chưa có done: mất kết nối giữa chừng.
    throw new ApiError(0, "NETWORK_ERROR", NETWORK_MESSAGE);
  },
};
