import { cn } from "cn";
import { isPastDay, relativeDay } from "@/app/components/mentor/mentor-utils";
import { BADGE, BRAND_SOFT, initials, TONE } from "@/app/components/profile/display";
import type { EvaluationTask, EvaluationTaskStatus } from "@/interface/evaluation";

/** Mentor còn phải làm; phiếu đã gửi hoặc đã hủy thì không. */
export const isOpenTask = (status: EvaluationTaskStatus) => status === "TODO" || status === "DRAFT";

export const formatDay = (value: string) => new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh", day: "2-digit", month: "2-digit", year: "numeric",
}).format(new Date(value));

export function PersonAvatar({ name, large = false }: { name: string; large?: boolean }) {
  return (
    <span aria-hidden="true" className={cn("inline-flex shrink-0 items-center justify-center rounded-full font-bold", BRAND_SOFT,
      large ? "size-14 text-lg" : "size-10 text-sm")}>
      {initials(name)}
    </span>
  );
}

/** Hạn của phiếu; phiếu chưa gửi kèm số ngày còn lại hoặc nhãn quá hạn. */
export function TaskDue({ task }: { task: EvaluationTask }) {
  if (!task.dueAt) return <>{task.context === "INTERVIEW" ? "Chưa hẹn lịch" : "Chưa có hạn"}</>;
  return (
    <span className="inline-flex flex-wrap items-center gap-x-2 gap-y-1">
      <span className="whitespace-nowrap">{formatDay(task.dueAt)}</span>
      {isOpenTask(task.status) && (isPastDay(task.dueAt)
        ? <span className={cn(BADGE, TONE.danger)}>Quá hạn</span>
        : <span className="text-xs text-muted-foreground">{relativeDay(task.dueAt)}</span>)}
    </span>
  );
}
