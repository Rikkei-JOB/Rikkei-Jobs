import { api } from "@/services/api";
import type { SkillComparisonItem } from "@/interface/skill-comparison";

/** Gọi endpoint so sánh tự đánh giá với kết quả đo của assessment-service (DG-02). */
export const skillComparisonService = {
  /** Danh sách so sánh điểm tự đánh giá và điểm đo theo từng kỹ năng: GET /api/v1/me/skill-comparison. */
  list: async (): Promise<SkillComparisonItem[]> => {
    const { data } = await api.get<SkillComparisonItem[]>("/me/skill-comparison");
    if (!Array.isArray(data)) throw new Error("Invalid skill comparison response");
    return data;
  },
};
