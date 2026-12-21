import { APPLICATION_STEPS, APPLICATION_STATUS, ONBOARDING_CONFIRMED_LABEL, formatApplicationDate } from "@/config/application-status";
import type { ApplicationHistoryItem, ApplicationStatus } from "@/interface/application";
import "./application-progress.css";

export function ApplicationProgress({ status, history, onboardConfirmedAt, title = "Tiến trình ứng tuyển", className = "journey-card" }: {
  status: ApplicationStatus; history: ApplicationHistoryItem[]; onboardConfirmedAt?: string | null;
  title?: string; className?: string;
}) {
  const terminal = status === "REJECTED" || status === "WITHDRAWN";
  const lastStep = terminal ? history.findLast(item => item.toStatus === status)?.fromStatus ?? "SUBMITTED" : status;
  const current = APPLICATION_STEPS.indexOf(lastStep);
  const confirmed = status === "HIRED" ? onboardConfirmedAt : null;
  const description = terminal ? `Đơn đã kết thúc: ${APPLICATION_STATUS[status].label}.`
    : confirmed ? `Nhà tuyển dụng đã xác nhận đi làm lúc ${formatApplicationDate(confirmed)}.`
      : status === "HIRED" ? "Ứng viên đã nhận offer. Đang chờ nhà tuyển dụng xác nhận đi làm."
        : status === "SUBMITTED" ? "Đang chờ nhà tuyển dụng xem xét hồ sơ."
          : `Hồ sơ đang ở giai đoạn ${APPLICATION_STATUS[status].label.toLocaleLowerCase("vi-VN")}.`;
  return <section aria-label={title} className={`application-progress ${className}`}>
    <h2 className="text-xl font-semibold text-heading">{title}</h2>
    <p className="text-muted-foreground mt-2">{description}</p>
    <ol className="journey-steps">
      {APPLICATION_STEPS.map((step, index) => <li key={step} aria-current={!terminal && !confirmed && index === current ? "step" : undefined} data-reached={index <= current} className="journey-step">
        <span>{index + 1}</span>
        <div>{APPLICATION_STATUS[step].label}</div>
      </li>)}
      <li data-reached={Boolean(confirmed)} className="journey-step">
        <span>{APPLICATION_STEPS.length + 1}</span>
        <div>{ONBOARDING_CONFIRMED_LABEL}</div>
      </li>
    </ol>
  </section>;
}
