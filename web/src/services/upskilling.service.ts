import { api } from "@/services/api";
import type { LearningPath } from "@/interface/learning-path";
import type { UpskillingFilters, UpskillingPage, UpskillingSummary } from "@/interface/upskilling";

export interface UpskillingListParams extends UpskillingFilters {
  page?: number;
  size?: number;
}

/** Gọi các endpoint theo dõi đào tạo bổ sung của cán bộ (DT-04). */
export const upskillingService = {
  /** Danh sách ứng viên: GET /api/v1/staff/upskilling. Chỉ gửi tham số có giá trị. */
  list: async (params: UpskillingListParams, signal?: AbortSignal): Promise<UpskillingPage> => {
    const query: Record<string, string | number> = {};
    for (const key of ["courseName", "classCode", "status", "skillId"] as const) {
      const value = params[key]?.trim();
      if (value) query[key] = value;
    }
    if (params.page !== undefined) query.page = params.page;
    if (params.size !== undefined) query.size = params.size;
    const { data } = await api.get<UpskillingPage>("/staff/upskilling", { params: query, signal });
    return data;
  },

  /** Thẻ số và top kỹ năng thiếu: GET /api/v1/staff/upskilling/summary. */
  summary: async (signal?: AbortSignal): Promise<UpskillingSummary> => {
    const { data } = await api.get<UpskillingSummary>("/staff/upskilling/summary", { signal });
    return data;
  },

  /** Lộ trình của một ứng viên (chỉ đọc): GET /api/v1/staff/upskilling/{userId}/learning-path. */
  learningPath: async (userId: string, signal?: AbortSignal): Promise<LearningPath> => {
    const { data } = await api.get<LearningPath>(
      `/staff/upskilling/${encodeURIComponent(userId)}/learning-path`,
      { signal },
    );
    if (!data || !Array.isArray(data.steps)) {
      throw new Error("Invalid candidate learning path response");
    }
    return data;
  },
};
