import { cn } from "cn";

import { GAP_PRIORITY } from "@/config/gap-priority";
import type { GapPriority } from "@/interface/gap-analysis";

interface PriorityBadgeProps {
  priority: GapPriority;
}

/** Nhãn hiển thị mức ưu tiên cải thiện kỹ năng còn thiếu (chữ đi kèm màu ngữ nghĩa). */
export function PriorityBadge({ priority }: PriorityBadgeProps) {
  const { label, className } = GAP_PRIORITY[priority];

  return (
    <span
      className={cn(
        "inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold",
        className,
      )}
    >
      {label}
    </span>
  );
}
