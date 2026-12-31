export type EvaluationContext = "INTERNSHIP" | "INTERVIEW";

export type EvaluationTaskStatus = "TODO" | "DRAFT" | "SUBMITTED" | "CANCELLED";

/** Một người mentor cần đánh giá (DG-04): thực tập sinh của một đợt hoặc ứng viên của một vòng phỏng vấn. */
export interface EvaluationTask {
  context: EvaluationContext;
  userId: string;
  candidateName: string;
  batchId: string | null;
  interviewRoundId: string | null;
  title: string;
  detail: string | null;
  dueAt: string | null;
  status: EvaluationTaskStatus;
  evaluationId: string | null;
  /** null: mentor phải tự chọn mẫu phiếu khi bắt đầu. */
  templateId: string | null;
  /** Chỉ có khi status là CANCELLED. */
  cancelReason: string | null;
  cancelledAt: string | null;
}

export interface EvaluationTaskList {
  items: EvaluationTask[];
  remaining: number;
}

export interface EvaluationTemplate {
  id: string;
  name: string;
  position: string | null;
}

export interface EvaluationCandidate {
  candidateName: string;
  skills: { code: string; name: string; score: number; level: "BASIC" | "FAIR" | "GOOD" | "EXCELLENT" | null }[];
  internship: {
    batchId: string;
    batchName: string | null;
    topicName: string | null;
    taskCount: number;
    tasks: { title: string; acceptedScore: number | null; acceptedAt: string | null }[];
  } | null;
}

export interface EvaluationScoreInput {
  criterionId: string;
  /** null: mới có nhận xét, chưa chấm điểm (chỉ ở phiếu nháp). */
  score: number | null;
  comment: string | null;
}

export interface EvaluationDraft {
  scores: EvaluationScoreInput[];
  overallComment: string | null;
}

/** Phiếu đánh giá đầy đủ tiêu chí, dùng cho màn nhập phiếu (DG-01). */
export interface Evaluation extends EvaluationDraft {
  id: string;
  status: "DRAFT" | "SUBMITTED" | "CANCELLED";
  criteria: { criterionId: string; skillCode: string; description: string; weight: number }[];
}

export interface ProfileEvaluationScore {
  skillCode: string;
  description: string;
  score: number;
  weight: number;
  comment: string | null;
}

export interface ProfileEvaluationResponse {
  evaluationId: string;
  mentorId: string;
  context: EvaluationContext;
  submittedAt: string;
  templateName: string;
  overallComment: string | null;
  scores: ProfileEvaluationScore[];
}
