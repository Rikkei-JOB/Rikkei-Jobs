import { cn } from "cn";
import { formatTime, isPastDay, relativeDay } from "@/app/components/mentor/mentor-utils";
import { BADGE, BRAND_SOFT, initials, TONE } from "@/app/components/profile/display";
import type { EvaluationTask } from "@/interface/evaluation";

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
  const day = new Intl.DateTimeFormat("vi-VN", { timeZone: "Asia/Ho_Chi_Minh", day: "2-digit", month: "2-digit", year: "numeric" })
    .format(new Date(task.dueAt));
  return (
    <span className="inline-flex flex-wrap items-center gap-x-2 gap-y-1">
      <span className="whitespace-nowrap">{task.context === "INTERVIEW" ? `${formatTime(task.dueAt)} ${day}` : day}</span>
      {task.status !== "SUBMITTED" && (isPastDay(task.dueAt)
        ? <span className={cn(BADGE, TONE.danger)}>Quá hạn</span>
        : <span className="text-xs text-muted-foreground">{relativeDay(task.dueAt)}</span>)}
    </span>
  );
}
