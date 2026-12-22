import type { StepStatus, UncoveredReason } from "@/interface/learning-path";

/** Nhãn tiếng Việt cho trạng thái bước lộ trình. */
export const STEP_STATUS_LABEL: Record<StepStatus, string> = {
  TODO: "Chưa học",
  DOING: "Đang học",
  DONE: "Hoàn thành",
};

/**
 * Lớp màu theo trạng thái bước, cùng bảng màu với trạng thái ghi danh.
 * Luôn hiển thị nhãn chữ đi kèm màu.
 */
export const STEP_STATUS_CLASS: Record<StepStatus, string> = {
  TODO: "border-border bg-muted text-muted-foreground",
  DOING: "border-[#FDE68A] bg-[#FFFBEB] text-[#92400E]",
  DONE: "border-[#BBF7D0] bg-[#F0FDF4] text-[#166534]",
};

/** Nhãn lý do kỹ năng chưa có bước trong lộ trình. */
export const UNCOVERED_REASON_LABEL: Record<UncoveredReason, string> = {
  NO_COURSE: "Chưa có khoá học phù hợp",
  SHARED_COURSE: "Dùng chung khoá với kỹ năng ưu tiên cao hơn",
};
