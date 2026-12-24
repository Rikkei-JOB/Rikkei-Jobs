"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { staffUpskillingKeys } from "@/hooks/staff-query-keys";
import { useAuthStore } from "@/hooks/use-auth-store";
import type { UpskillingFilters } from "@/interface/upskilling";
import { upskillingService } from "@/services/upskilling.service";

/** Danh sách ứng viên đang đào tạo bổ sung; giữ dữ liệu cũ khi chuyển trang để bảng không nháy. */
export function useUpskillingList(filters: UpskillingFilters, page: number) {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: staffUpskillingKeys.list(viewerId, filters, page),
    queryFn: ({ signal }) => upskillingService.list({ ...filters, page }, signal),
    placeholderData: keepPreviousData,
    staleTime: 30_000,
  });
}

/** Số liệu tổng và top kỹ năng thiếu. */
export function useUpskillingSummary() {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: staffUpskillingKeys.summary(viewerId),
    queryFn: ({ signal }) => upskillingService.summary(signal),
    staleTime: 30_000,
  });
}

/** Lộ trình của ứng viên đang chọn; 404 là trạng thái bình thường nên không thử lại. */
export function useCandidateLearningPath(userId: string | null) {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: staffUpskillingKeys.path(viewerId, userId ?? ""),
    queryFn: ({ signal }) => upskillingService.learningPath(userId as string, signal),
    enabled: userId !== null,
    retry: false,
    staleTime: 0,
  });
}
