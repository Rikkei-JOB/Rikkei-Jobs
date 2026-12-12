/** Một kỹ năng nằm trong khung tự đánh giá của ứng viên (DG-02). */
export interface SelfAssessmentSkill {
  skillId: string;
  code: string;
  name: string;
  description: string | null;
}

/** Mục tiêu gắn với khung tự đánh giá (vị trí mẫu hoặc tin tuyển dụng). */
export interface SelfAssessmentTarget {
  type: "POSITION" | "JOB";
  name: string | null;
}

/** Khung tự đánh giá trả về từ backend. `nextAllowedAt` khác null nghĩa là đang bị khoá gửi lại. */
export interface SelfAssessmentTemplate {
  templateId: string;
  name: string;
  isDefault: boolean;
  target: SelfAssessmentTarget | null;
  nextAllowedAt: string | null;
  skills: SelfAssessmentSkill[];
}

/** Điểm tự đánh giá của một kỹ năng khi gửi lên backend. */
export interface SelfAssessmentScorePayload {
  skillId: string;
  score: number;
  note?: string;
}

/** Dữ liệu gửi lên khi ứng viên nộp bản tự đánh giá năng lực. */
export interface SubmitSelfAssessmentPayload {
  templateId: string;
  scores: SelfAssessmentScorePayload[];
}

/** Kết quả trả về sau khi lưu bản tự đánh giá thành công. */
export interface SelfAssessmentCreated {
  id: string;
  templateId: string;
  submittedAt: string;
  nextAllowedAt: string;
}
