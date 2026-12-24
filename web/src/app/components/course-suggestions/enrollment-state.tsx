import { cn } from "cn";

import { ENROLLMENT_STATUS_CLASS, enrollmentStatusLabel } from "@/config/enrollment-status";
import type { EnrollmentStatus } from "@/interface/course-suggestions";

interface EnrollmentStateProps {
  status: EnrollmentStatus;
  progress: number;
  score: number | null;
  className?: string;
}

/** Hiển thị trạng thái ghi danh khoá học (chữ kèm màu ngữ nghĩa) và thanh tiến độ khi đang học. */
export function EnrollmentState({ status, progress, score, className }: EnrollmentStateProps) {
  const label = enrollmentStatusLabel(status, progress, score);
  const clampedProgress = Number.isFinite(progress)
    ? Math.min(100, Math.max(0, Math.round(progress)))
    : 0;

  return (
    <div className={cn("inline-flex flex-col gap-1.5", className)}>
      <span
        className={cn(
          "inline-flex w-fit items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold",
          ENROLLMENT_STATUS_CLASS[status],
        )}
      >
        {label}
      </span>
      {status === "IN_PROGRESS" && (
        <div
          role="progressbar"
          aria-label="Tiến độ khoá học"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={clampedProgress}
          className="h-1.5 w-28 overflow-hidden rounded-full bg-muted"
        >
          <div
            className="h-full rounded-full bg-[#92400E]"
            style={{ width: `${clampedProgress}%` }}
          />
        </div>
      )}
    </div>
  );
}
