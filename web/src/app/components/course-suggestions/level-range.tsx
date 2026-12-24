import { cn } from "cn";

import { levelRangeLabel } from "@/config/course-level";
import type { SkillLevel } from "@/interface/course-suggestions";

interface LevelRangeProps {
  from: SkillLevel;
  to: SkillLevel;
  className?: string;
}

/** Nhãn dạng viên hiển thị dải cấp độ của một khoá học gợi ý. */
export function LevelRange({ from, to, className }: LevelRangeProps) {
  const label = levelRangeLabel(from, to);

  return (
    <span
      aria-label={`Cấp độ khoá học: ${label}`}
      className={cn(
        "inline-flex items-center rounded-full border border-border bg-muted px-2.5 py-0.5 text-xs font-semibold text-foreground",
        className,
      )}
    >
      {label}
    </span>
  );
}
