/**
 * Nhãn tiếng Việt và lớp màu cho badge độ lệch tự đánh giá so với điểm đo.
 * Chỉ áp dụng cho `OVER` (Warning) và `UNDER` (Info), không hiển thị nhãn lệch cho `MATCH`.
 * Màu sắc luôn đi kèm nhãn chữ để không chỉ phân biệt bằng màu.
 */
export const COMPARISON_FLAG_LABEL: Record<
  "OVER" | "UNDER",
  { label: string; className: string }
> = {
  OVER: {
    label: "Tự đánh giá cao hơn thực tế",
    className: "border-[#FDE68A] bg-[#FFFBEB] text-[#92400E]",
  },
  UNDER: {
    label: "Tự đánh giá thấp hơn thực tế",
    className: "border-[#BFDBFE] bg-[#EFF6FF] text-[#1E3A8A]",
  },
};
