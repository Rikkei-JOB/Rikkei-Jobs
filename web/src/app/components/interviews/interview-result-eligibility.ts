import type { InterviewRound } from "@/interface/hr-application";
import { formatApplicationDate } from "@/config/application-status";

export function interviewResultBlockedReason(round: InterviewRound, now = Date.now()): string | null {
  const schedule = round.schedule;
  if (!schedule || !["SCHEDULED", "DONE"].includes(schedule.status) || !Number.isFinite(Date.parse(schedule.endAt)))
    return "Cần có lịch phỏng vấn đã xác nhận và không bị huỷ để cập nhật kết quả.";
  return now < Date.parse(schedule.endAt)
    ? `Chỉ có thể cập nhật kết quả từ ${formatApplicationDate(schedule.endAt)} (giờ Việt Nam).`
    : null;
}
