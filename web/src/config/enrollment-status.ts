import type { EnrollmentStatus } from "@/interface/course-suggestions";

/**
 * Lớp màu theo trạng thái ghi danh, lấy theo bảng màu của `Alert` để đồng nhất.
 * Luôn hiển thị nhãn chữ đi kèm màu.
 */
export const ENROLLMENT_STATUS_CLASS: Record<EnrollmentStatus, string> = {
  ENROLLED: "border-[#BFDBFE] bg-[#EFF6FF] text-[#1E3A8A]",
  IN_PROGRESS: "border-[#FDE68A] bg-[#FFFBEB] text-[#92400E]",
  COMPLETED: "border-[#BBF7D0] bg-[#F0FDF4] text-[#166534]",
};

/** Nhãn tiếng Việt cho trạng thái ghi danh, kèm tiến độ (%) hoặc điểm khi đã hoàn thành. */
export function enrollmentStatusLabel(
  status: EnrollmentStatus,
  progress: number,
  score: number | null,
): string {
  switch (status) {
    case "ENROLLED":
      return "Đã ghi danh";
    case "IN_PROGRESS":
      return `Đang học ${progress}%`;
    case "COMPLETED": {
      if (score === null || Number.isNaN(score)) return "Hoàn thành";
      const formatted = score.toLocaleString("vi-VN", { maximumFractionDigits: 2 });
      return `Hoàn thành (điểm ${formatted})`;
    }
  }
}
