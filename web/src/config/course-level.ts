import type { SkillLevel } from "@/interface/course-suggestions";

/** Nhãn tiếng Việt tương ứng với từng bậc năng lực (theo docs/conventions.md mục 6). */
export const COURSE_LEVEL: Record<SkillLevel, string> = {
  BASIC: "Cơ bản",
  FAIR: "Khá",
  GOOD: "Tốt",
  EXCELLENT: "Xuất sắc",
};

/** Bậc năng lực của một điểm 0–100. */
export function levelOfScore(score: number): SkillLevel {
  if (score >= 85) return "EXCELLENT";
  if (score >= 70) return "GOOD";
  return score >= 40 ? "FAIR" : "BASIC";
}

/** Ghép nhãn dải cấp độ khoá học (ví dụ "Khá – Tốt"), hoặc một nhãn duy nhất khi hai đầu trùng nhau. */
export function levelRangeLabel(from: SkillLevel, to: SkillLevel): string {
  if (from === to) return COURSE_LEVEL[from];
  return `${COURSE_LEVEL[from]} – ${COURSE_LEVEL[to]}`;
}
