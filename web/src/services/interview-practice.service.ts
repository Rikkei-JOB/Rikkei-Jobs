import { api } from "@/services/api";

/** AI-03: luyện phỏng vấn theo JD (ai-service /me/interview-practices). */
export type PracticeStatus = "IN_PROGRESS" | "DONE";
export type PracticeQuestionType = "TECH" | "BEHAVIOR";

/** answer..suggestion là null khi chưa trả lời câu này. */
export interface PracticeQuestion {
  id: string;
  order: number;
  type: PracticeQuestionType;
  question: string;
  answer: string | null;
  score: number | null;
  feedback: string | null;
  suggestion: string | null;
}

/** questions rỗng ở danh sách lịch sử; overallScore, summary có khi DONE. */
export interface Practice {
  id: string;
  jobId: string;
  jobTitle: string;
  status: PracticeStatus;
  overallScore: number | null;
  summary: string | null;
  createdAt: string;
  questions: PracticeQuestion[];
}

const BASE = "/me/interview-practices";

export const interviewPracticeService = {
  history: async () => (await api.get<Practice[]>(BASE)).data,
  get: async (id: string) => (await api.get<Practice>(`${BASE}/${id}`)).data,
  start: async (jobId: string) => (await api.post<Practice>(BASE, { jobId })).data,
  answer: async (id: string, questionId: string, answer: string) =>
    (await api.post<PracticeQuestion>(`${BASE}/${id}/questions/${questionId}/answer`, { answer })).data,
  finish: async (id: string) => (await api.post<Practice>(`${BASE}/${id}/finish`)).data,
};
