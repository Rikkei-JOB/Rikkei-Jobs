import { api } from "@/services/api";
import type {
  CourseSuggestions,
  EnrollPayload,
  EnrollmentRecord,
} from "@/interface/course-suggestions";

/** Gọi các endpoint gợi ý khoá học và ghi danh LMS của learning-service (DT-02). */
export const courseSuggestionsService = {
  /** Gợi ý khoá học bổ sung theo mục tiêu đã lưu: GET /api/v1/me/course-suggestions. */
  suggestions: async (): Promise<CourseSuggestions> => {
    const { data } = await api.get<CourseSuggestions>("/me/course-suggestions");
    if (!data || !Array.isArray(data.items)) {
      throw new Error("Invalid course suggestions response");
    }
    return data;
  },

  /** Ghi danh một khoá học trên LMS cho một kỹ năng: POST /api/v1/me/enrollments. */
  enroll: async (payload: EnrollPayload): Promise<EnrollmentRecord> =>
    (await api.post<EnrollmentRecord>("/me/enrollments", payload)).data,

  /** Danh sách khoá học ứng viên đã ghi danh: GET /api/v1/me/enrollments. */
  enrollments: async (): Promise<EnrollmentRecord[]> => {
    const { data } = await api.get<EnrollmentRecord[]>("/me/enrollments");
    if (!Array.isArray(data)) throw new Error("Invalid enrollments response");
    return data;
  },

  /** Đồng bộ lại tiến độ và kết quả các khoá đã ghi danh từ LMS: POST /api/v1/me/enrollments/refresh. */
  refresh: async (): Promise<EnrollmentRecord[]> => {
    const { data } = await api.post<EnrollmentRecord[]>("/me/enrollments/refresh");
    if (!Array.isArray(data)) throw new Error("Invalid refresh enrollments response");
    return data;
  },
};
