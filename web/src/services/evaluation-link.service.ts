import { env } from "@/config/env";
import { ApiError } from "@/services/api";

export type EvaluationStatus = "DRAFT" | "SUBMITTED";

interface EvaluationSession {
  evaluationId: string;
  accessToken: string;
  expiresAt: string;
  candidateName: string;
  batchCode: string;
}

interface RedeemedLink extends EvaluationSession {
  status: EvaluationStatus;
}

interface Criterion {
  criterionId: string;
  skillCode: string;
  description: string;
  weight: number;
}

export interface EvaluationScoreInput {
  criterionId: string;
  score: number;
  comment: string | null;
}

export interface InternshipEvaluation {
  id: string;
  status: EvaluationStatus;
  criteria: Criterion[];
  scores: EvaluationScoreInput[];
  overallComment: string | null;
}

interface DraftInput {
  scores: EvaluationScoreInput[];
  overallComment: string | null;
}

const sessionKey = (evaluationId: string) => `tt04-evaluation:${evaluationId}`;

async function request<T>(path: string, { token, body, method = "GET", signal }: {
  token?: string;
  body?: unknown;
  method?: "GET" | "POST" | "PUT";
  signal?: AbortSignal;
}): Promise<T> {
  const response = await fetch(env.apiUrl + path, {
    method,
    headers: {
      ...(body !== undefined && { "Content-Type": "application/json" }),
      ...(token && { Authorization: `Bearer ${token}` }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    cache: "no-store",
    referrerPolicy: "no-referrer",
    signal,
  });
  if (!response.ok) {
    const error = await response.json().catch(() => null);
    throw new ApiError(response.status, error?.code, error?.message ?? "Không thể tải phiếu đánh giá.");
  }
  return response.json() as Promise<T>;
}

export const evaluationLinkService = {
  async redeem(token: string, signedInToken: string | null, signal: AbortSignal) {
    const session = await request<RedeemedLink>("/evaluate/redeem", {
      method: "POST", body: { token }, token: signedInToken ?? undefined, signal,
    });
    if (!signal.aborted) sessionStorage.setItem(sessionKey(session.evaluationId), JSON.stringify(session));
    return session;
  },

  session(evaluationId: string): EvaluationSession {
    const raw = sessionStorage.getItem(sessionKey(evaluationId));
    const session = raw ? JSON.parse(raw) as EvaluationSession : null;
    if (!session || session.evaluationId !== evaluationId || !session.accessToken ||
        !(Date.parse(session.expiresAt) > Date.now())) {
      sessionStorage.removeItem(sessionKey(evaluationId));
      throw new ApiError(401, "INVALID_EVALUATION_SESSION",
        "Phiên đánh giá đã hết hạn. Vui lòng mở lại liên kết từ lms-pm.");
    }
    return session;
  },

  get(session: EvaluationSession, signal?: AbortSignal) {
    return request<InternshipEvaluation>(`/evaluations/${encodeURIComponent(session.evaluationId)}`,
      { token: session.accessToken, signal });
  },

  save(session: EvaluationSession, body: DraftInput) {
    return request<InternshipEvaluation>(`/evaluations/${encodeURIComponent(session.evaluationId)}`,
      { method: "PUT", token: session.accessToken, body });
  },

  submit(session: EvaluationSession) {
    return request<InternshipEvaluation>(`/evaluations/${encodeURIComponent(session.evaluationId)}/submit`,
      { method: "POST", token: session.accessToken });
  },
};
