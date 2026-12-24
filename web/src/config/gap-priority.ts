import type { GapPriority } from "@/interface/gap-analysis";

/**
 * Nhãn tiếng Việt và lớp màu cho badge mức ưu tiên khoảng thiếu năng lực.
 * Màu lấy theo bảng màu của `Alert` để đồng nhất; luôn hiển thị nhãn chữ đi kèm màu.
 */
export const GAP_PRIORITY: Record<GapPriority, { label: string; className: string }> = {
  HIGH: { label: "Cao", className: "border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C]" },
  MEDIUM: { label: "Trung bình", className: "border-[#FDE68A] bg-[#FFFBEB] text-[#92400E]" },
  LOW: { label: "Thấp", className: "border-border bg-muted text-muted-foreground" },
};
