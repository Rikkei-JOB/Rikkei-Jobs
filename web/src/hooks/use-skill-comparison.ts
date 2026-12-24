"use client";

import { useQuery } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { skillComparisonService } from "@/services/skill-comparison.service";

// Khoá cache gắn với id người đăng nhập để tài khoản khác trong cùng tab không đọc nhầm dữ liệu
// và khớp với khoá mà `useSubmitSelfAssessment` làm mới sau khi gửi tự đánh giá.
export const skillComparisonKeys = {
  all: (viewerId: string | null | undefined) => ["skill-comparison", viewerId ?? null] as const,
};

/** Lấy danh sách so sánh điểm tự đánh giá và điểm đo đã xác minh của ứng viên đang đăng nhập. */
export function useSkillComparison() {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: skillComparisonKeys.all(viewerId),
    queryFn: skillComparisonService.list,
    // Lỗi 503 hiện ngay kèm nút "Thử lại" thủ công thay vì tự thử lại ngầm.
    retry: false,
    staleTime: 0,
    refetchOnWindowFocus: false,
  });
}
