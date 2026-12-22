import { api } from "@/services/api";
import type { LearningPath, LearningPathHistory } from "@/interface/learning-path";

/** Gọi các endpoint lộ trình học của learning-service (DT-03). */
export const learningPathService = {
  /** Lộ trình đang dùng: GET /api/v1/me/learning-path. */
  get: async (): Promise<LearningPath> => {
    const { data } = await api.get<LearningPath>("/me/learning-path");
    if (!data || !Array.isArray(data.steps)) {
      throw new Error("Invalid learning path response");
    }
    return data;
  },

  /** Tạo lộ trình mới theo mục tiêu đã lưu: POST /api/v1/me/learning-path. */
  create: async (): Promise<LearningPath> => {
    const { data } = await api.post<LearningPath>("/me/learning-path");
    if (!data || !Array.isArray(data.steps)) {
      throw new Error("Invalid create learning path response");
    }
    return data;
  },

  /** Lịch sử lộ trình đã lưu trữ: GET /api/v1/me/learning-path/history. */
  history: async (): Promise<LearningPathHistory> => {
    const { data } = await api.get<LearningPathHistory>("/me/learning-path/history");
    if (!data || !Array.isArray(data.items)) {
      throw new Error("Invalid learning path history response");
    }
    return data;
  },
};
