import { api } from "@/services/api";
import type {
  CandidateSearchParams,
  CandidateSearchResult,
  InviteCreated,
  JobApplicationStats,
} from "@/interface/sourcing";

const job = (id: string) => `/jobs/${encodeURIComponent(id)}`;

/** DN-03: tìm ứng viên, danh sách quan tâm và lời mời (company-service). */
export const sourcingService = {
  search: async (jobId: string, params: CandidateSearchParams, signal?: AbortSignal) =>
    (await api.get<CandidateSearchResult>(`${job(jobId)}/candidates`, {
      params: {
        size: 20,
        ...params,
        skillIds: params.skillIds?.length ? params.skillIds.join(",") : undefined,
        q: params.q?.trim() || undefined,
      },
      signal,
    })).data,

  shortlist: async (jobId: string, page: number, signal?: AbortSignal) =>
    (await api.get<CandidateSearchResult>(`${job(jobId)}/shortlist`, { params: { page, size: 20 }, signal })).data,

  addShortlist: async (jobId: string, candidateId: string) =>
    (await api.post(`${job(jobId)}/shortlist/${encodeURIComponent(candidateId)}`)).data,

  removeShortlist: async (jobId: string, candidateId: string) =>
    (await api.delete(`${job(jobId)}/shortlist/${encodeURIComponent(candidateId)}`)).data,

  invite: async (jobId: string, candidateId: string, message: string) =>
    (await api.post<InviteCreated>(`${job(jobId)}/invite/${encodeURIComponent(candidateId)}`, { message })).data,

  applicationStats: async (signal?: AbortSignal) =>
    (await api.get<JobApplicationStats>("/companies/me/jobs/application-stats", { signal })).data,
};
