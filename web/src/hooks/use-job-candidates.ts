"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import type { CandidateSearchParams } from "@/interface/sourcing";
import { sourcingService } from "@/services/sourcing.service";

// Khoá cache gắn với id người dùng, như use-my-jobs.ts, để HR khác trong cùng tab không đọc nhầm.
const root = (userId: string | undefined, jobId: string) => ["sourcing", userId ?? null, jobId] as const;

export const sourcingKeys = {
  all: root,
  search: (userId: string | undefined, jobId: string, params: CandidateSearchParams) =>
    [...root(userId, jobId), "search", params.minScore ?? null, (params.skillIds ?? []).join(","), params.q ?? "",
      params.page ?? 1] as const,
  shortlist: (userId: string | undefined, jobId: string, page: number) =>
    [...root(userId, jobId), "shortlist", page] as const,
};

export function useJobCandidates(jobId: string, params: CandidateSearchParams, enabled = true) {
  const userId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: sourcingKeys.search(userId, jobId, params),
    queryFn: ({ signal }) => sourcingService.search(jobId, params, signal),
    enabled,
    placeholderData: keepPreviousData,
  });
}

export function useJobShortlist(jobId: string, page: number, enabled = true) {
  const userId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: sourcingKeys.shortlist(userId, jobId, page),
    queryFn: ({ signal }) => sourcingService.shortlist(jobId, page, signal),
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** Làm mới cả tab Gợi ý lẫn tab Quan tâm: một thao tác đổi trạng thái ở cả hai nơi. */
function useRefreshSourcing(jobId: string) {
  const client = useQueryClient();
  const userId = useAuthStore((state) => state.user?.id);
  return () => client.invalidateQueries({ queryKey: root(userId, jobId) });
}

export function useToggleShortlist(jobId: string) {
  const refresh = useRefreshSourcing(jobId);
  return useMutation({
    mutationFn: ({ candidateId, shortlisted }: { candidateId: string; shortlisted: boolean }) =>
      shortlisted
        ? sourcingService.removeShortlist(jobId, candidateId)
        : sourcingService.addShortlist(jobId, candidateId),
    onSettled: refresh,
  });
}

export function useInviteCandidate(jobId: string) {
  const refresh = useRefreshSourcing(jobId);
  return useMutation({
    mutationFn: ({ candidateId, message }: { candidateId: string; message: string }) =>
      sourcingService.invite(jobId, candidateId, message),
    onSettled: refresh,
  });
}
