import { api } from "@/services/api";
import type { WorkMode } from "@/interface/job";

/** Một thẻ "Việc làm phù hợp với bạn" (AI-01, ai-service). */
export interface JobRecommendation {
  jobId: string;
  title: string;
  companyName: string | null;
  companyLogoUrl: string | null;
  city: string | null;
  workMode: WorkMode | null;
  deadline: string | null;
  /** Điểm khớp 0–100 (DN-06). */
  score: number;
  metSkills: string[];
  missingSkills: string[];
  explanation: string;
  /** true: explanation do AI viết (gắn nhãn "Do AI tạo"); false: câu mặc định dựng từ dữ liệu khớp. */
  aiGenerated: boolean;
}

/** GET /api/v1/me/job-recommendations; refresh = true bỏ qua lời giải thích đã lưu 24 giờ. */
export const jobRecommendationService = {
  mine: async (refresh = false) => {
    const { data } = await api.get<JobRecommendation[]>("/me/job-recommendations", { params: { limit: 10, refresh: refresh || undefined } });
    if (!Array.isArray(data)) throw new Error("Invalid job recommendations response");
    return data;
  },
};
