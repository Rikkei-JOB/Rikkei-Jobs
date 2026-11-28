import { api } from "@/services/api";
import type { InvitationFeed, InvitationPrefs } from "@/interface/invitation";

const BASE = "/recruitment/me";

/** DN-03: lời mời và tuỳ chọn nhận lời mời của ứng viên (recruitment-service). */
export const invitationService = {
  list: async (status: string | undefined, page: number, signal?: AbortSignal) =>
    (await api.get<InvitationFeed>(`${BASE}/invitations`, { params: { status, page, size: 10 }, signal })).data,

  decline: async (id: string, blockCompany: boolean) =>
    (await api.post(`${BASE}/invitations/${encodeURIComponent(id)}/decline`, { blockCompany })).data,

  prefs: async (signal?: AbortSignal) =>
    (await api.get<InvitationPrefs>(`${BASE}/invitation-prefs`, { signal })).data,

  savePrefs: async (pausedUntil: string | null, levels: string[]) =>
    (await api.put<InvitationPrefs>(`${BASE}/invitation-prefs`, { pausedUntil, levels })).data,

  unblock: async (companyId: string) =>
    (await api.delete(`${BASE}/invitation-blocks/${encodeURIComponent(companyId)}`)).data,
};
