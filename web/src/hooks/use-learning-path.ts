"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { ApiError, getErrorMessage } from "@/services/api";
import { learningPathService } from "@/services/learning-path.service";

// Khoá cache gắn với id người đăng nhập để tài khoản khác trong cùng tab không đọc nhầm dữ liệu.
export const pathKeys = {
  all: (v: string | undefined) => ["learning-path", v ?? null] as const,
  current: (v: string | undefined) => [...pathKeys.all(v), "current"] as const,
  history: (v: string | undefined) => [...pathKeys.all(v), "history"] as const,
};

/** Lộ trình đang dùng; 404 LEARNING_PATH_NOT_FOUND là trạng thái bình thường nên không thử lại. */
export function useLearningPath() {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: pathKeys.current(viewerId),
    queryFn: () => learningPathService.get(),
    retry: false,
    // GET đồng bộ LMS nên không gọi lại mỗi lần quay về tab; nút "Cập nhật tiến độ" vẫn làm mới tức thì.
    staleTime: 30_000,
    refetchOnWindowFocus: false,
  });
}

/** Lịch sử các lộ trình đã lưu trữ. */
export function useLearningPathHistory() {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: pathKeys.history(viewerId),
    queryFn: () => learningPathService.history(),
    retry: false,
    staleTime: 0,
  });
}

/** Tạo lộ trình mới; thành công thì làm mới lộ trình và gợi ý/ghi danh khoá học. */
export function useCreateLearningPath() {
  const viewerId = useAuthStore((s) => s.user?.id);
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => learningPathService.create(),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: pathKeys.all(viewerId) });
      // Khoá trùng với courseKeys.all; viết thẳng để tránh import vòng với use-course-suggestions.
      void queryClient.invalidateQueries({ queryKey: ["course-suggestions", viewerId ?? null] });
    },
    onError: (error) => {
      // 409 LEARNING_PATH_ACTIVE: lộ trình đã được tạo ở nơi khác (tab khác), tải lại để hiện nó.
      if (error instanceof ApiError && error.status === 409 && error.code === "LEARNING_PATH_ACTIVE") {
        void queryClient.invalidateQueries({ queryKey: pathKeys.all(viewerId) });
      }
    },
  });
}

/** Ứng viên chưa có lộ trình (404 LEARNING_PATH_NOT_FOUND). */
export function isPathNotFound(error: unknown): boolean {
  return (
    error instanceof ApiError && error.status === 404 && error.code === "LEARNING_PATH_NOT_FOUND"
  );
}

/** Thông báo lỗi tiếng Việt khi tạo lộ trình. */
export function createPathErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 409 && error.code === "LEARNING_PATH_ACTIVE") {
      return "Bạn đang có một lộ trình đang chạy";
    }
    if (error.status === 409 && error.code === "NO_LEARNING_STEPS") {
      return "Không còn khoá học nào để lập lộ trình cho mục tiêu này";
    }
    if (error.status === 404 && error.code === "TARGET_NOT_SET") {
      return "Bạn chưa chọn mục tiêu nghề nghiệp";
    }
    if (error.status === 503) {
      return "Hệ thống học tập tạm thời không phản hồi, thử lại sau";
    }
  }
  return getErrorMessage(error);
}
