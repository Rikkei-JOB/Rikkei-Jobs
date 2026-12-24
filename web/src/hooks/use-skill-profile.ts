"use client";

import { useQuery } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { skillService } from "@/services/skill.service";

// Khoá cache gắn với id người đăng nhập để tài khoản khác trong cùng tab không đọc nhầm dữ liệu.
export const skillProfileKeys = {
  all: (viewerId?: string | null) => ["skill-profile", viewerId ?? null] as const,
  composite: (viewerId?: string | null, userId?: string) =>
    [...skillProfileKeys.all(viewerId), "composite", userId ?? "me"] as const,
  badges: (viewerId?: string | null, userId?: string) =>
    [...skillProfileKeys.all(viewerId), "badges", userId ?? "me"] as const,
};

/** Chỉ số năng lực chung theo vị trí mục tiêu của hồ sơ đang xem. */
export function useComposite(userId?: string, enabled = true) {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: skillProfileKeys.composite(viewerId, userId),
    queryFn: () => skillService.getComposite(userId),
    enabled,
    retry: false,
    staleTime: 30_000,
  });
}

/** Danh sách huy hiệu năng lực đã xác thực đang hiệu lực của hồ sơ đang xem. */
export function useBadges(userId?: string, enabled = true) {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: skillProfileKeys.badges(viewerId, userId),
    queryFn: () => skillService.getBadges(userId),
    enabled,
    retry: false,
    staleTime: 30_000,
  });
}
