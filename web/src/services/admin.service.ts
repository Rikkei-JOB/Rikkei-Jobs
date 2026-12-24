import { api } from "@/services/api";
import type {
  AdminEvidence,
  AdminSkill,
  ChangeLog,
  ChangeLogQuery,
  CreateSkillPayload,
  DataReport,
  DataReportStatus,
  DeleteSkillResult,
  DeleteTemplateResult,
  EvaluationTemplate,
  EvidenceUpdatePayload,
  PageView,
  ScoreWeight,
  ScoreWeights,
  TemplatePayload,
  UpdateSkillPayload,
} from "@/interface/admin";
import type { Role } from "@/interface/auth";
import type { PageResult } from "@/interface/company";

/** Một tài khoản trong trang quản trị. status LOCKED = bị cán bộ/quản trị khoá. */
export interface AdminUser {
  id: string;
  email: string;
  fullName: string;
  role: Role;
  lmsUserId: string | null;
  companyId: string | null;
  status: "ACTIVE" | "LOCKED";
  lockedReason: string | null;
  lockedAt: string | null;
  createdAt: string;
}

export interface AdminUserSummary { total: number; locked: number; byRole: Record<Role, number> }

export interface AdminUserQuery { q?: string; role?: Role; status?: "ACTIVE" | "LOCKED"; page: number; size?: number }

/**
 * API quản trị, chỉ ADMIN, qua gateway /api/v1/admin/...: tài khoản ở identity-service (/admin/users); mẫu phiếu
 * đánh giá ở assessment-service; kỹ năng, trọng số, báo sai, nhật ký ở profile-service (NT-12).
 */
export const adminService = {
  users: async (query: AdminUserQuery) =>
    (await api.get<PageResult<AdminUser>>("/admin/users", { params: { ...query, q: query.q || undefined } })).data,
  userSummary: async () => (await api.get<AdminUserSummary>("/admin/users/summary")).data,
  lockUser: async (id: string, reason: string) => (await api.patch<AdminUser>(`/admin/users/${id}/lock`, { reason })).data,
  unlockUser: async (id: string) => (await api.patch<AdminUser>(`/admin/users/${id}/unlock`)).data,

  listSkills: async () => (await api.get<AdminSkill[]>("/admin/skills")).data,
  createSkill: async (payload: CreateSkillPayload) => (await api.post<AdminSkill>("/admin/skills", payload)).data,
  updateSkill: async (id: string, payload: UpdateSkillPayload) =>
    (await api.put<AdminSkill>(`/admin/skills/${id}`, payload)).data,
  deleteSkill: async (id: string, reason?: string) =>
    (await api.delete<DeleteSkillResult>(`/admin/skills/${id}`, { params: { reason: reason || undefined } })).data,

  getWeights: async () => (await api.get<ScoreWeights>("/admin/score-weights")).data,
  saveWeights: async (weights: ScoreWeight[], reason?: string) =>
    (await api.put<ScoreWeights>("/admin/score-weights", { weights, reason: reason || undefined })).data,

  listTemplates: async () => (await api.get<EvaluationTemplate[]>("/admin/evaluation-templates")).data,
  createTemplate: async (payload: TemplatePayload) =>
    (await api.post<EvaluationTemplate>("/admin/evaluation-templates", payload)).data,
  updateTemplate: async (id: string, payload: TemplatePayload) =>
    (await api.put<EvaluationTemplate>(`/admin/evaluation-templates/${id}`, payload)).data,
  deleteTemplate: async (id: string, reason?: string) =>
    (await api.delete<DeleteTemplateResult>(`/admin/evaluation-templates/${id}`, { params: { reason: reason || undefined } })).data,

  updateEvidence: async (id: string, payload: EvidenceUpdatePayload) =>
    (await api.put<AdminEvidence>(`/admin/evidences/${id}`, payload)).data,

  listReports: async (status: DataReportStatus | undefined, page: number, size: number) =>
    (await api.get<PageView<DataReport>>("/admin/data-reports", { params: { status, page, size } })).data,
  resolveReport: async (id: string, status: Exclude<DataReportStatus, "OPEN">, resolution: string) =>
    (await api.put<DataReport>(`/admin/data-reports/${id}`, { status, resolution })).data,

  listChangeLogs: async ({ entity, entityId, from, to, page, size }: ChangeLogQuery) =>
    (
      await api.get<PageView<ChangeLog>>("/admin/change-logs", {
        params: { entity, entityId: entityId || undefined, from: from || undefined, to: to || undefined, page, size },
      })
    ).data,
};

/** Ứng viên báo bằng chứng sai và xem kết quả (NT-12): /api/v1/me/data-reports. */
export const dataReportService = {
  mine: async () => (await api.get<DataReport[]>("/me/data-reports")).data,
  create: async (evidenceId: string, content: string) =>
    (await api.post<DataReport>("/me/data-reports", { evidenceId, content })).data,
};
