import type { SkillLevel } from "@/interface/skill";

// Bậc kỹ năng theo thang đỏ thương hiệu (DESIGN.md: không thêm màu ngoài bảng màu).
export const LEVEL_CONFIG: Record<
  NonNullable<SkillLevel>,
  { label: string; badgeClass: string; barClass: string }
> = {
  EXCELLENT: {
    label: "Xuất sắc",
    badgeClass: "bg-[#B4232D] text-white border-[#B4232D]",
    barClass: "bg-[#941C25]",
  },
  GOOD: {
    label: "Tốt",
    badgeClass: "bg-[#FFF1F2] text-[#941C25] border-[#FECDD3]",
    barClass: "bg-[#B4232D]",
  },
  FAIR: {
    label: "Khá",
    badgeClass: "bg-[#FFF7F7] text-[#B4232D] border-[#FBD5D8]",
    barClass: "bg-[#E07A82]",
  },
  BASIC: {
    label: "Cơ bản",
    badgeClass: "bg-slate-100 text-slate-700 border-slate-200",
    barClass: "bg-slate-400",
  },
};
