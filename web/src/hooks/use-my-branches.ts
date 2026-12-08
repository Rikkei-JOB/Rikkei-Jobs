"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { branchService } from "@/services/branch.service";
import type { BranchPayload, BranchStatus } from "@/interface/branch";

// Khoá cache gắn với id người dùng để HR khác trong cùng tab không đọc nhầm chi nhánh của người trước.
export const branchKeys = { mine: (userId: string | undefined) => ["branches", userId ?? null] as const };

export function useMyBranches(enabled = true) {
  const userId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: branchKeys.mine(userId),
    queryFn: branchService.list,
    enabled,
  });
}

export function useCreateBranch() {
  const queryClient = useQueryClient();
  const userId = useAuthStore((state) => state.user?.id);
  return useMutation({
    mutationFn: (payload: BranchPayload) => branchService.create(payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: branchKeys.mine(userId) }),
  });
}

export function useUpdateBranch() {
  const queryClient = useQueryClient();
  const userId = useAuthStore((state) => state.user?.id);
  return useMutation({
    mutationFn: ({ id, payload }: { id: string; payload: BranchPayload }) => branchService.update(id, payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: branchKeys.mine(userId) }),
  });
}

export function useChangeBranchStatus() {
  const queryClient = useQueryClient();
  const userId = useAuthStore((state) => state.user?.id);
  return useMutation({
    mutationFn: ({ id, status }: { id: string; status: BranchStatus }) => branchService.changeStatus(id, status),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: branchKeys.mine(userId) }),
  });
}
