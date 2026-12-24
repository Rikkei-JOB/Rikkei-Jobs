import { ApiError, getErrorMessage } from "@/services/api";
import type { ChangeEntity, DataReportStatus, EvaluationContext, WeightSource } from "@/interface/admin";

export { formatDateTime } from "@/app/components/sync/sync-format";

export const WEIGHT_SOURCE_LABEL: Record<WeightSource, string> = {
  LMS: "Học tập (LMS)",
  EXAM: "Thi (Khảo thí)",
  INTERNSHIP: "Thực tập",
  MENTOR: "Mentor đánh giá",
};

export const ENTITY_LABEL: Record<ChangeEntity, string> = {
  SKILL: "Kỹ năng",
  SCORE_WEIGHT: "Trọng số",
  EVALUATION_TEMPLATE: "Mẫu phiếu",
  PROFILE: "Hồ sơ",
  EVIDENCE: "Bằng chứng",
  DATA_REPORT: "Báo sai",
  SCORE_ADJUSTMENT: "Điểm chỉnh tay",
};

export const CONTEXT_LABEL: Record<EvaluationContext, string> = {
  INTERNSHIP: "Thực tập",
  INTERVIEW: "Phỏng vấn",
};

export const REPORT_STATUS_LABEL: Record<DataReportStatus, string> = {
  OPEN: "Chờ xử lý",
  RESOLVED: "Đã xử lý",
  REJECTED: "Từ chối",
};

const REPORT_TONE: Record<DataReportStatus, string> = { OPEN: "pending", RESOLVED: "active", REJECTED: "muted" };

export function ReportStatusBadge({ status }: { status: DataReportStatus }) {
  return <span className="adm-badge" data-tone={REPORT_TONE[status]}>{REPORT_STATUS_LABEL[status]}</span>;
}

/** Lỗi theo trường từ 400 VALIDATION_ERROR ({ errors: { field: message } }). */
export function fieldError(error: unknown, field: string): string | undefined {
  if (error instanceof ApiError && error.errors && typeof error.errors === "object") {
    const value = (error.errors as Record<string, unknown>)[field];
    return typeof value === "string" ? value : undefined;
  }
  return undefined;
}

/** Thông báo lỗi chung; nếu chỉ có lỗi theo trường thì hiện luôn các lỗi đó cho dễ hiểu. */
export function errorText(error: unknown): string {
  if (error instanceof ApiError && error.errors && typeof error.errors === "object") {
    const messages = Object.values(error.errors as Record<string, unknown>).filter((v) => typeof v === "string");
    if (messages.length > 0) return messages.join(". ");
  }
  return getErrorMessage(error);
}

/** Số gọn: 30 thay vì 30.00, 12.5 giữ nguyên. */
export function formatNumber(value: number): string {
  return Number(value.toFixed(2)).toLocaleString("vi-VN");
}
