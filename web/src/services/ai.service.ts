import { api } from "@/services/api";
import type { PageResult } from "@/interface/company";

export type AiFeature = "RECOMMEND" | "CV" | "PRACTICE" | "CHAT" | "TEST";
export type AiCallStatus = "OK" | "ERROR" | "BLOCKED";

/** Cấu hình AI (ai-service /admin/ai-config, AI-05). baseUrl null: đang dùng Mock. keyStorageReady: máy chủ lưu được API key. */
export interface AiConfig {
  providerName: string;
  baseUrl: string | null;
  model: string;
  temperature: number;
  maxTokens: number;
  dailyLimitPerUser: number;
  enabled: boolean;
  updatedBy: string | null;
  updatedAt: string;
  keyStorageReady: boolean;
  /** 4 ký tự cuối của key đang dùng, null khi chưa có; API không trả cả key. */
  keyLast4: string | null;
}

/** apiKey trống: giữ key đang lưu, miễn là baseUrl không đổi. */
export type AiConfigInput = Pick<AiConfig, "providerName" | "model" | "temperature" | "maxTokens" | "dailyLimitPerUser" | "enabled"> & { baseUrl: string; apiKey: string };

/** Một lần gọi AI; prompt và phản hồi đã che email, số điện thoại, CCCD. */
export interface AiLog {
  id: number;
  userId: string;
  feature: AiFeature;
  provider: string;
  model: string;
  promptMasked: string;
  response: string | null;
  tokensIn: number | null;
  tokensOut: number | null;
  latencyMs: number | null;
  status: AiCallStatus;
  errorMessage: string | null;
  createdAt: string;
}

export interface AiLogQuery { feature?: AiFeature; userId?: string; status?: AiCallStatus; from?: string; to?: string; page: number; size?: number }

interface UsageCounts { total: number; ok: number; error: number; blocked: number; tokensIn: number; tokensOut: number }
export interface AiUsageSummary {
  from: string;
  to: string;
  total: UsageCounts;
  byDay: (UsageCounts & { date: string })[];
  byFeature: (UsageCounts & { feature: AiFeature })[];
}

/** resetAt: lúc có lượt mới (0 giờ ngày mai, giờ Việt Nam). */
export interface AiStatus { enabled: boolean; message: string | null; dailyLimit: number; usedToday: number; remainingToday: number; resetAt: string }

export const aiService = {
  status: async () => (await api.get<AiStatus>("/ai/status")).data,
  config: async () => (await api.get<AiConfig>("/admin/ai-config")).data,
  saveConfig: async (body: AiConfigInput) => (await api.put<AiConfig>("/admin/ai-config", body)).data,
  testPrompt: async (prompt: string) =>
    (await api.post<{ maskedPrompt: string; response: string }>("/admin/ai-config/test-prompt", { prompt })).data,
  logs: async (query: AiLogQuery) => (await api.get<PageResult<AiLog>>("/admin/ai-logs", { params: query })).data,
  summary: async (range: { from?: string; to?: string }) =>
    (await api.get<AiUsageSummary>("/admin/ai-usage/summary", { params: range })).data,
};
