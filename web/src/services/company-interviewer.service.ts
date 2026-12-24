import { api } from "@/services/api";

export interface CompanyInterviewer {
  id: string;
  fullName: string | null;
  email: string;
}

export const companyInterviewerService = {
  async list(signal?: AbortSignal): Promise<CompanyInterviewer[]> {
    const { data } = await api.get<CompanyInterviewer[]>("/companies/me/interviewers", { signal });
    if (!Array.isArray(data)) throw new Error("Không tải được danh sách HR. Vui lòng thử lại.");
    return data;
  },
};
