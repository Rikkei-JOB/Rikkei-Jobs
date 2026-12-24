import type { SkillSource } from "@/interface/skill";

/** NT-12: kiểu dữ liệu của trang Quản trị và báo dữ liệu sai (profile-service). */

export interface PageView<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

export interface AdminSkill {
  id: string;
  code: string;
  name: string;
  group: string;
  active: boolean;
  /** Đã có bằng chứng, điểm hoặc ánh xạ nguồn: xoá chỉ tắt. */
  inUse: boolean;
}

export interface CreateSkillPayload {
  code: string;
  name: string;
  group: string;
  reason?: string;
}

export interface UpdateSkillPayload {
  name: string;
  group: string;
  /** Bỏ trống thì giữ trạng thái hiện tại. */
  active?: boolean;
  reason?: string;
}

export interface DeleteSkillResult {
  id: string;
  deleted: boolean;
  deactivated: boolean;
  message: string;
}

export type WeightSource = "LMS" | "EXAM" | "INTERNSHIP" | "MENTOR";

export interface ScoreWeight {
  source: WeightSource;
  weight: number;
}

export interface ScoreWeights {
  weights: ScoreWeight[];
  total: number;
  updatedAt: string | null;
}

/** Bối cảnh dùng mẫu phiếu (DG-01): đánh giá thực tập hoặc phỏng vấn. */
export type EvaluationContext = "INTERNSHIP" | "INTERVIEW";

/** Tiêu chí gắn với một kỹ năng; trọng số là tỉ lệ tương đối giữa các tiêu chí của mẫu. */
export interface Criterion {
  id: string;
  skillCode: string;
  description: string;
  weight: number;
  sortOrder: number;
}

/** Mẫu phiếu ở assessment-service. inUse: đã có phiếu dùng mẫu nên không đổi được tiêu chí, bối cảnh; xoá chỉ tắt. */
export interface EvaluationTemplate {
  id: string;
  name: string;
  position: string | null;
  context: EvaluationContext;
  active: boolean;
  inUse: boolean;
  criteria: Criterion[];
}

export interface TemplatePayload {
  name: string;
  position?: string | null;
  context: EvaluationContext;
  active: boolean;
  criteria: { skillCode: string; description: string; weight: number }[];
  reason?: string;
}

export interface DeleteTemplateResult {
  id: string;
  deleted: boolean;
  deactivated: boolean;
  message: string;
}

export interface AdminEvidence {
  id: string;
  userId: string;
  skillId: string;
  skillName: string | null;
  source: SkillSource;
  title: string;
  score: number;
  recordedAt: string;
  verified: boolean;
  fromExternalRecord: boolean;
}

export interface EvidenceUpdatePayload {
  score?: number;
  title?: string;
  reason: string;
}

export type DataReportStatus = "OPEN" | "RESOLVED" | "REJECTED";

export interface DataReport {
  id: string;
  userId: string;
  candidateName: string | null;
  candidateEmail: string | null;
  evidenceId: string | null;
  evidenceTitle: string;
  skillName: string;
  content: string;
  status: DataReportStatus;
  resolution: string | null;
  resolvedAt: string | null;
  createdAt: string;
  /** Bằng chứng hiện tại (chỉ có ở màn ADMIN, null nếu đã bị xoá). */
  evidence: AdminEvidence | null;
}

export type ChangeEntity = "SKILL" | "SCORE_WEIGHT" | "EVALUATION_TEMPLATE" | "PROFILE" | "EVIDENCE" | "DATA_REPORT" | "SCORE_ADJUSTMENT";

export interface ChangeLog {
  id: string;
  entity: ChangeEntity;
  entityId: string;
  field: string;
  oldValue: string | null;
  newValue: string | null;
  reason: string | null;
  adminId: string;
  createdAt: string;
}

export interface ChangeLogQuery {
  entity?: ChangeEntity;
  entityId?: string;
  from?: string;
  to?: string;
  page: number;
  size: number;
}
