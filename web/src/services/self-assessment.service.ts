import { ApiError, api } from "@/services/api";
import type {
  SelfAssessmentCreated,
  SelfAssessmentTemplate,
  SubmitSelfAssessmentPayload,
} from "@/interface/self-assessment";

/** Gọi các endpoint tự đánh giá năng lực của assessment-service (DG-02). */
export const selfAssessmentService = {
  /** Lấy khung tự đánh giá hiện tại của ứng viên: GET /api/v1/me/self-assessment/template. */
  template: async (): Promise<SelfAssessmentTemplate> => {
    const { data } = await api.get<SelfAssessmentTemplate>("/me/self-assessment/template");
    if (
      !data ||
      typeof data !== "object" ||
      Array.isArray(data) ||
      typeof data.templateId !== "string" ||
      !Array.isArray(data.skills)
    ) {
      throw new Error("Invalid self assessment template response");
    }
    return data;
  },

  /** Nộp bản tự đánh giá năng lực: POST /api/v1/me/self-assessments. */
  submit: async (payload: SubmitSelfAssessmentPayload): Promise<SelfAssessmentCreated> =>
    (await api.post<SelfAssessmentCreated>("/me/self-assessments", payload)).data,
};

/** Trích xuất mốc thời gian được gửi lại khi backend trả 409 SELF_ASSESSMENT_TOO_SOON. */
export function getNextAllowedAt(error: unknown): string | null {
  if (
    !(error instanceof ApiError) ||
    error.status !== 409 ||
    error.code !== "SELF_ASSESSMENT_TOO_SOON" ||
    !error.errors ||
    typeof error.errors !== "object" ||
    Array.isArray(error.errors)
  ) {
    return null;
  }

  const nextAllowedAt = (error.errors as Record<string, unknown>).nextAllowedAt;
  return typeof nextAllowedAt === "string" ? nextAllowedAt : null;
}
