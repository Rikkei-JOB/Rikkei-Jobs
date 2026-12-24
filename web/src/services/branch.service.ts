import { api } from "@/services/api";
import type { Branch, BranchPayload, BranchStatus } from "@/interface/branch";

/** Các endpoint /api/v1/companies/me/branches/... dành cho HR quản lý chi nhánh công ty mình. */
export const branchService = {
  list: async (): Promise<Branch[]> => {
    const { data } = await api.get<Branch[]>("/companies/me/branches");
    return Array.isArray(data) ? data : [];
  },

  create: async (payload: BranchPayload): Promise<Branch> =>
    (await api.post<Branch>("/companies/me/branches", payload)).data,

  update: async (id: string, payload: BranchPayload): Promise<Branch> =>
    (await api.put<Branch>(`/companies/me/branches/${id}`, payload)).data,

  changeStatus: async (id: string, status: BranchStatus): Promise<Branch> =>
    (await api.patch<Branch>(`/companies/me/branches/${id}/status`, { status })).data,
};
