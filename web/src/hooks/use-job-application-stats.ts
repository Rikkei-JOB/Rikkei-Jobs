"use client";

import { useQuery } from "@tanstack/react-query";
import * as React from "react";
import { useAuthStore } from "@/hooks/use-auth-store";
import type { JobApplicationStatsItem } from "@/interface/sourcing";
import { sourcingService } from "@/services/sourcing.service";

/**
 * DN-03: số đơn theo từng JD cho bảng /hr/jobs.
 *
 * Tải bằng một request riêng sau khi bảng JD đã hiện. Số đơn thuộc recruitment-service; nếu nó lỗi thì
 * cột "Ứng viên" hiện gạch ngang chứ bảng JD không được hỏng theo.
 */
export function useJobApplicationStats(enabled = true) {
  const userId = useAuthStore((state) => state.user?.id);
  const token = useAuthStore(state => state.token);
  const query = useQuery({
    queryKey: ["jobs", userId ?? null, "application-stats", token] as const,
    queryFn: ({ signal }) => sourcingService.applicationStats(signal),
    enabled,
    retry: false,
    staleTime: 0,
    refetchOnMount: "always",
  });

  const byJob = React.useMemo(() => {
    const map = new Map<string, JobApplicationStatsItem>();
    for (const item of query.data?.items ?? []) map.set(item.jobId, item);
    return map;
  }, [query.data]);

  return { ...query, byJob };
}
