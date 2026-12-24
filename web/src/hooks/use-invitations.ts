"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { invitationService } from "@/services/invitation.service";

const root = (userId: string | undefined) => ["invitations", userId ?? null] as const;

export function useInvitations(status: string | undefined, page: number, enabled = true) {
  const userId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: [...root(userId), "list", status ?? null, page] as const,
    queryFn: ({ signal }) => invitationService.list(status, page, signal),
    enabled,
  });
}

export function useInvitationPrefs(enabled = true) {
  const userId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: [...root(userId), "prefs"] as const,
    queryFn: ({ signal }) => invitationService.prefs(signal),
    enabled,
  });
}

function useRefreshInvitations() {
  const client = useQueryClient();
  const userId = useAuthStore((state) => state.user?.id);
  return () => client.invalidateQueries({ queryKey: root(userId) });
}

export function useDeclineInvitation() {
  const refresh = useRefreshInvitations();
  return useMutation({
    mutationFn: ({ id, blockCompany }: { id: string; blockCompany: boolean }) =>
      invitationService.decline(id, blockCompany),
    onSettled: refresh,
  });
}

export function useSaveInvitationPrefs() {
  const refresh = useRefreshInvitations();
  return useMutation({
    mutationFn: ({ pausedUntil, levels }: { pausedUntil: string | null; levels: string[] }) =>
      invitationService.savePrefs(pausedUntil, levels),
    onSettled: refresh,
  });
}

export function useUnblockCompany() {
  const refresh = useRefreshInvitations();
  return useMutation({
    mutationFn: (companyId: string) => invitationService.unblock(companyId),
    onSettled: refresh,
  });
}
