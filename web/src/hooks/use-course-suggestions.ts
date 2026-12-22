"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { gapKeys } from "@/hooks/use-gap-analysis";
import { useAuthStore } from "@/hooks/use-auth-store";
import { pathKeys } from "@/hooks/use-learning-path";
import type { EnrollmentRecord } from "@/interface/course-suggestions";
import { ApiError, getErrorMessage } from "@/services/api";
import { courseSuggestionsService } from "@/services/course-suggestions.service";

// Khoá cache gắn với id người đăng nhập để tài khoản khác trong cùng tab không đọc nhầm dữ liệu.
export const courseKeys = {
  all: (v: string | undefined) => ["course-suggestions", v ?? null] as const,
  suggestions: (v: string | undefined) => [...courseKeys.all(v), "suggestions"] as const,
  enrollments: (v: string | undefined) => [...courseKeys.all(v), "enrollments"] as const,
};

/** Gợi ý khoá học theo mục tiêu đã lưu; lỗi hiện ngay, không tự thử lại ngầm. */
export function useCourseSuggestions() {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: courseKeys.suggestions(viewerId),
    queryFn: () => courseSuggestionsService.suggestions(),
    retry: false,
    staleTime: 0,
  });
}

/** Danh sách khoá học đã ghi danh của ứng viên. */
export function useEnrollments() {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: courseKeys.enrollments(viewerId),
    queryFn: () => courseSuggestionsService.enrollments(),
    retry: false,
    staleTime: 0,
  });
}

/** Ghi danh khoá học; thành công thì làm mới gợi ý và phân tích khoảng thiếu. */
export function useEnroll() {
  const viewerId = useAuthStore((s) => s.user?.id);
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: courseSuggestionsService.enroll,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: courseKeys.all(viewerId) });
      void queryClient.invalidateQueries({ queryKey: gapKeys.analysisAll(viewerId) });
      void queryClient.invalidateQueries({ queryKey: pathKeys.all(viewerId) });
    },
    onError: (error) => {
      // 409: đã ghi danh từ trước, dữ liệu trên màn hình đã cũ nên tải lại.
      if (error instanceof ApiError && error.status === 409) {
        void queryClient.invalidateQueries({ queryKey: courseKeys.all(viewerId) });
        void queryClient.invalidateQueries({ queryKey: pathKeys.all(viewerId) });
      }
    },
  });
}

/** Đồng bộ tiến độ từ LMS; ghi thẳng kết quả vào cache rồi làm mới các cache liên quan. */
export function useRefreshEnrollments() {
  const viewerId = useAuthStore((s) => s.user?.id);
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: courseSuggestionsService.refresh,
    onSuccess: (data) => {
      queryClient.setQueryData(courseKeys.enrollments(viewerId), data);
      void queryClient.invalidateQueries({ queryKey: courseKeys.all(viewerId) });
      void queryClient.invalidateQueries({ queryKey: gapKeys.analysisAll(viewerId) });
      void queryClient.invalidateQueries({ queryKey: pathKeys.all(viewerId) });
    },
  });
}

/** Thông báo lỗi tiếng Việt khi ghi danh. */
export function enrollErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 409) return "Bạn đã ghi danh khoá này";
    if (error.status === 503) return "LMS tạm thời không phản hồi, thử lại sau";
  }
  return getErrorMessage(error);
}

/** Khoá đã hoàn thành nhưng bằng chứng năng lực chưa đồng bộ xong. */
export function isEvidencePending(record: EnrollmentRecord): boolean {
  return record.status === "COMPLETED" && !record.evidenceSynced;
}
