"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { pathKeys } from "@/hooks/use-learning-path";
import type { SetTargetPayload } from "@/interface/gap-analysis";
import { ApiError } from "@/services/api";
import { gapAnalysisService } from "@/services/gap-analysis.service";

// Khoá cache gắn với id người đăng nhập để tài khoản khác trong cùng tab không đọc nhầm dữ liệu.
export const gapKeys = {
  all: (viewerId: string | undefined) => ["gap-analysis", viewerId ?? null] as const,
  positions: (viewerId: string | undefined) => [...gapKeys.all(viewerId), "positions"] as const,
  target: (viewerId: string | undefined) => [...gapKeys.all(viewerId), "target"] as const,
  analysisAll: (viewerId: string | undefined) => [...gapKeys.all(viewerId), "analysis"] as const,
  analysis: (viewerId: string | undefined, jobId: string | null) =>
    [...gapKeys.analysisAll(viewerId), jobId] as const,
};

/** Danh sách vị trí mục tiêu mẫu để ứng viên chọn. */
export function useTargetPositions() {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: gapKeys.positions(viewerId),
    queryFn: () => gapAnalysisService.positions(),
    staleTime: 5 * 60 * 1000,
  });
}

/** Mục tiêu đã lưu của ứng viên; không thử lại vì 404 TARGET_NOT_SET là trạng thái bình thường. */
export function useMyTarget() {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: gapKeys.target(viewerId),
    queryFn: () => gapAnalysisService.target(),
    retry: false,
  });
}

/** Kết quả phân tích khoảng thiếu cho mục tiêu đã lưu hoặc xem thử theo jobId. */
export function useGapAnalysis(jobId?: string) {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: gapKeys.analysis(viewerId, jobId ?? null),
    queryFn: () => gapAnalysisService.analysis(jobId),
    // Lỗi 503 hiện ngay kèm nút "Thử lại" thủ công thay vì tự thử lại ngầm.
    retry: false,
    staleTime: 0,
  });
}

/** Lưu hoặc đổi mục tiêu của ứng viên rồi làm mới toàn bộ cache phân tích khoảng thiếu. */
export function useSetTarget() {
  const viewerId = useAuthStore((s) => s.user?.id);
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SetTargetPayload) => gapAnalysisService.setTarget(payload),
    onSuccess: (target) => {
      queryClient.setQueryData(gapKeys.target(viewerId), target);
      void queryClient.invalidateQueries({ queryKey: gapKeys.analysisAll(viewerId) });
      void queryClient.invalidateQueries({ queryKey: pathKeys.all(viewerId) });
    },
  });
}

/** Kiểm tra lỗi trả về có phải trạng thái ứng viên chưa đặt mục tiêu (404 TARGET_NOT_SET) hay không. */
export function isTargetNotSet(error: unknown): boolean {
  return error instanceof ApiError && error.status === 404 && error.code === "TARGET_NOT_SET";
}
