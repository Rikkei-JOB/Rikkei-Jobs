import { api } from "@/services/api";
import type {
  GapAnalysis,
  GapTarget,
  SetTargetPayload,
  TargetPosition,
} from "@/interface/gap-analysis";

/** Gọi các endpoint phân tích khoảng thiếu năng lực của learning-service (DT-01). */
export const gapAnalysisService = {
  /** Danh sách vị trí mục tiêu mẫu: GET /api/v1/target-positions. */
  positions: async (): Promise<TargetPosition[]> => {
    const { data } = await api.get<TargetPosition[]>("/target-positions");
    if (!Array.isArray(data)) throw new Error("Invalid target positions response");
    return data;
  },

  /** Mục tiêu đã lưu của ứng viên đang đăng nhập: GET /api/v1/me/target. */
  target: async (): Promise<GapTarget> => (await api.get<GapTarget>("/me/target")).data,

  /** Lưu hoặc đổi mục tiêu (vị trí mẫu hoặc JD): PUT /api/v1/me/target. */
  setTarget: async (payload: SetTargetPayload): Promise<GapTarget> =>
    (await api.put<GapTarget>("/me/target", payload)).data,

  /** Phân tích khoảng thiếu theo mục tiêu đã lưu hoặc xem thử theo JD: GET /api/v1/me/gap-analysis. */
  analysis: async (jobId?: string): Promise<GapAnalysis> => {
    const { data } = await api.get<GapAnalysis>("/me/gap-analysis", {
      params: jobId ? { jobId } : undefined,
    });
    if (!data || !Array.isArray(data.items)) throw new Error("Invalid gap analysis response");
    return data;
  },
};
