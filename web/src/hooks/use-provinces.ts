"use client";

import { useQuery } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { provinceService } from "@/services/province.service";

/** Danh sách tỉnh/thành (tĩnh) nên giữ cache 24 giờ. */
export function useProvinces(enabled = true) {
  const userId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: ["provinces", userId ?? null],
    queryFn: provinceService.list,
    enabled,
    staleTime: 24 * 60 * 60_000,
  });
}
