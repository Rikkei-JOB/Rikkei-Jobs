/** Loại mục tiêu dùng để phân tích khoảng thiếu năng lực (DT-01). */
export type GapTargetType = "POSITION" | "JOB";

/** Mức ưu tiên cần cải thiện cho từng kỹ năng còn thiếu. */
export type GapPriority = "HIGH" | "MEDIUM" | "LOW";

/** Vị trí mục tiêu mẫu trong danh mục của learning-service. */
export interface TargetPosition {
  id: string;
  code: string;
  name: string;
  description: string | null;
  skillCount: number;
}

/** Mục tiêu đã lưu hoặc đang phân tích. `name` là null khi JD đã lưu không còn khả dụng. */
export interface GapTarget {
  type: GapTargetType;
  id: string;
  name: string | null;
}

/** Thông tin rút gọn của một kỹ năng trong kết quả phân tích khoảng thiếu. */
export interface GapSkillRef {
  id: string;
  code: string;
  name: string;
}

/** `required` là mức điểm yêu cầu, `mandatory` là kỹ năng bắt buộc; `current` và `gap` có tối đa 2 chữ số thập phân. */
export interface GapItem {
  skill: GapSkillRef;
  mandatory: boolean;
  required: number;
  current: number;
  gap: number;
  priority: GapPriority;
}

/** Kết quả phân tích khoảng thiếu năng lực cho mục tiêu hiện tại hoặc một JD xem thử. */
export interface GapAnalysis {
  target: GapTarget;
  readiness: number;
  items: GapItem[];
}

/** Dữ liệu gửi lên khi đặt mục tiêu là một vị trí mẫu hoặc một JD. */
export type SetTargetPayload = { positionId: string } | { jobId: string };
