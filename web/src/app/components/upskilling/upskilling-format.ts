import type { GapTarget } from "@/interface/gap-analysis";
import type { UpskillingEnrollmentStatus, UpskillingMissingSkill } from "@/interface/upskilling";

/** Mục tiêu hiển thị trong bảng; không bao giờ trả chuỗi "null" hay "undefined". */
export function targetLabel(target: GapTarget | null | undefined): string {
  if (!target) return "Chưa đặt mục tiêu";
  const name = typeof target.name === "string" ? target.name.trim() : "";
  if (name) return name;
  return target.type === "JOB" ? "Theo tin tuyển dụng" : "Chưa đặt mục tiêu";
}

/** Mức sẵn sàng dạng "72%"; chưa phân tích hoặc giá trị không hợp lệ thì hiện "Chưa có phân tích". */
export function readinessLabel(readiness: number | null | undefined): string {
  if (typeof readiness !== "number" || !Number.isFinite(readiness)) return "Chưa có phân tích";
  return `${Math.round(readiness)}%`;
}

const STATUS_LABELS: Record<UpskillingEnrollmentStatus, string> = {
  ENROLLED: "Đã ghi danh",
  IN_PROGRESS: "Đang học",
  COMPLETED: "Đã hoàn thành",
};

/** Nhãn tiếng Việt của trạng thái ghi danh; giá trị lạ trả về "Không rõ". */
export function statusLabel(status: UpskillingEnrollmentStatus | string | null | undefined): string {
  return (status && STATUS_LABELS[status as UpskillingEnrollmentStatus]) || "Không rõ";
}

/** Tách tối đa `max` kỹ năng thiếu để hiện thành chip; `extra` là số kỹ năng còn lại ("+n"). */
export function missingSkillsSummary(
  skills: readonly UpskillingMissingSkill[] | null | undefined,
  max = 3,
): { shown: UpskillingMissingSkill[]; extra: number } {
  const list = Array.isArray(skills) ? skills : [];
  const limit = Math.max(0, Math.floor(max));
  return { shown: list.slice(0, limit), extra: Math.max(0, list.length - limit) };
}
