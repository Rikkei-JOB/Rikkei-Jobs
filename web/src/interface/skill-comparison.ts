/** Cờ nhận xét độ lệch giữa điểm tự đánh giá và điểm đo đã xác minh (DG-02). */
export type ComparisonFlag = "OVER" | "UNDER" | "MATCH";

/**
 * Một dòng so sánh tự đánh giá với kết quả đo của ứng viên cho từng kỹ năng đã tự chấm.
 * `measured` là null khi chưa có điểm đo đã xác minh; `gap = self − measured` và `flag` là null khi `measured` null.
 */
export interface SkillComparisonItem {
  skill: {
    id: string;
    code: string;
    name: string;
  };
  measured: number | null;
  self: number;
  gap: number | null;
  flag: ComparisonFlag | null;
}
