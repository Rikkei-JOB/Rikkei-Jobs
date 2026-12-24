"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { jobRecommendationService } from "@/services/job-recommendation.service";

// Khoá gắn với id người đăng nhập để tài khoản khác trong cùng tab không đọc nhầm dữ liệu.
const key = (viewerId: string | undefined) => ["job-recommendations", viewerId ?? null] as const;

/** Gợi ý việc làm của ứng viên đang đăng nhập; chỉ chạy khi enabled (role CANDIDATE). */
export function useJobRecommendations(enabled: boolean) {
  const viewerId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: key(viewerId),
    queryFn: () => jobRecommendationService.mine(),
    enabled,
    staleTime: 5 * 60 * 1000,
  });
}

/** Nút làm mới: tính lại lời giải thích (refresh=true) rồi thay dữ liệu trong cache. */
export function useRefreshJobRecommendations() {
  const viewerId = useAuthStore((state) => state.user?.id);
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => jobRecommendationService.mine(true),
    onSuccess: (data) => queryClient.setQueryData(key(viewerId), data),
  });
}
