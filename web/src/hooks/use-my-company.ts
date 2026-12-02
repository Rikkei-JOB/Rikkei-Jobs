"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { jobBoardKeys } from "@/hooks/use-job-board";
import { companyService } from "@/services/company.service";
import type { Company } from "@/interface/company";

// Khoá cache gắn với id người dùng để HR khác trong cùng tab không đọc nhầm công ty của người trước.
export const companyKeys = { mine: (userId: string | undefined) => ["company", "me", userId ?? null] as const };

export function useMyCompany(
  enabled: boolean,
  options?: { refetchOnMount?: boolean | "always"; retry?: boolean | number },
) {
  const userId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: companyKeys.mine(userId),
    queryFn: companyService.getMine,
    enabled,
    refetchOnMount: options?.refetchOnMount,
    retry: options?.retry,
  });
}

export function useUpdateMyCompany() {
  const queryClient = useQueryClient();
  const userId = useAuthStore((state) => state.user?.id);
  return useMutation({
    mutationFn: companyService.updateMine,
    onSuccess: (company: Company) => queryClient.setQueryData(companyKeys.mine(userId), company),
  });
}

export function useUploadMyLogo() {
  const queryClient = useQueryClient();
  const userId = useAuthStore((state) => state.user?.id);
  return useMutation({
    mutationFn: companyService.uploadLogo,
    onSuccess: (company: Company) => {
      queryClient.setQueryData(companyKeys.mine(userId), company);
      // Logo công ty cũng nằm trong cache bảng việc làm công khai nên phải làm mới.
      void queryClient.invalidateQueries({ queryKey: jobBoardKeys.all });
    },
  });
}
