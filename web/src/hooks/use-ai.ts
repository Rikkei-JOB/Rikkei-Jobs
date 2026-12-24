"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { aiService, type AiConfigInput, type AiLogQuery } from "@/services/ai.service";

// Khoá gắn với id người đăng nhập để tài khoản khác trong cùng tab không đọc nhầm dữ liệu.
const root = (userId: string | undefined) => ["ai", userId ?? null] as const;

/** AI đang bật không, còn bao nhiêu lượt hôm nay (mọi vai trò). */
export function useAiStatus(enabled = true) {
  const userId = useAuthStore(state => state.user?.id);
  return useQuery({ queryKey: [...root(userId), "status"], queryFn: aiService.status, enabled: enabled && Boolean(userId), staleTime: 60_000 });
}

export function useAiConfig() {
  const userId = useAuthStore(state => state.user?.id);
  return useQuery({ queryKey: [...root(userId), "config"], queryFn: aiService.config, enabled: Boolean(userId) });
}

/** Lưu xong cập nhật cache cấu hình và làm mới trạng thái, nhật ký, thống kê. */
export function useSaveAiConfig() {
  const client = useQueryClient();
  const userId = useAuthStore(state => state.user?.id);
  return useMutation({
    mutationFn: (input: AiConfigInput) => aiService.saveConfig(input),
    onSuccess: data => {
      client.setQueryData([...root(userId), "config"], data);
      client.invalidateQueries({ queryKey: [...root(userId), "status"] });
    },
  });
}

/** Thử prompt sinh một dòng nhật ký mới (feature TEST) nên làm mới nhật ký và thống kê. */
export function useTestAiPrompt() {
  const client = useQueryClient();
  const userId = useAuthStore(state => state.user?.id);
  return useMutation({
    mutationFn: (prompt: string) => aiService.testPrompt(prompt),
    onSettled: () => {
      for (const part of ["logs", "summary", "status"]) client.invalidateQueries({ queryKey: [...root(userId), part] });
    },
  });
}

export function useAiLogs(query: AiLogQuery) {
  const userId = useAuthStore(state => state.user?.id);
  return useQuery({ queryKey: [...root(userId), "logs", query], queryFn: () => aiService.logs(query), enabled: Boolean(userId), placeholderData: keepPreviousData });
}

export function useAiUsageSummary(range: { from?: string; to?: string }) {
  const userId = useAuthStore(state => state.user?.id);
  return useQuery({ queryKey: [...root(userId), "summary", range], queryFn: () => aiService.summary(range), enabled: Boolean(userId), placeholderData: keepPreviousData });
}
