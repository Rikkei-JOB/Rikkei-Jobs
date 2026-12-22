import { api } from "@/services/api";
import type { ApplicationDetail, ApplicationPage, ApplicationStatus, ApplicationSummary, ApplyPayload } from "@/interface/application";

const own = "/recruitment/me/applications";
export const applicationService = {
  async apply(jobId: string, payload: ApplyPayload): Promise<ApplicationDetail> {
    return (await api.post<ApplicationDetail>(`/recruitment/jobs/${encodeURIComponent(jobId)}/apply`, payload)).data;
  },
  async list(params: { status?: ApplicationStatus; page?: number; size?: number } = {}, signal?: AbortSignal): Promise<ApplicationPage> {
    return (await api.get<ApplicationPage>(own, { params, signal })).data;
  },
  async detail(id: string): Promise<ApplicationDetail> {
    return (await api.get<ApplicationDetail>(`${own}/${encodeURIComponent(id)}`)).data;
  },
  async withdraw(id: string, payload: { reason: string }): Promise<ApplicationDetail> {
    return (await api.post<ApplicationDetail>(`${own}/${encodeURIComponent(id)}/withdraw`, payload)).data;
  },
  async downloadSnapshot(id: string): Promise<Blob> {
    return (await api.get<Blob>(`/recruitment/applications/${encodeURIComponent(id)}/cv`, { responseType: "blob" })).data;
  },
};

export async function activeApplicationsByJob(signal: AbortSignal) {
  const byJob = new Map<string, ApplicationSummary>();
  const size = 100;
  let page = 1;
  while (true) {
    const result = await applicationService.list({ page, size }, signal);
    for (const application of result.items) {
      if (application.status !== "REJECTED" && application.status !== "WITHDRAWN" && !byJob.has(application.jobId)) {
        byJob.set(application.jobId, application);
      }
    }
    if (page * size >= result.total || !result.items.length) return byJob;
    page++;
  }
}
