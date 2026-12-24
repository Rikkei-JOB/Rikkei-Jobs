import { APPLICATION_STATUS, ONBOARDING_CONFIRMED_LABEL, formatApplicationDate } from "@/config/application-status";
import type { ApplicationHistoryItem } from "@/interface/application";

export function ApplicationHistory({ items, onboardConfirmedAt }: { items: ApplicationHistoryItem[]; onboardConfirmedAt?: string | null }) {
  return <section className="journey-card">
    <h2 className="mb-5 font-semibold">Lịch sử ứng tuyển</h2>
    <ol className="space-y-5">{items.map(item => <li key={item.id} className="border-l-2 border-primary/25 pl-4">
      <p className="text-sm font-medium">{item.fromStatus ? `${APPLICATION_STATUS[item.fromStatus].label} → ` : ""}{APPLICATION_STATUS[item.toStatus].label}</p>
      <time dateTime={item.createdAt} className="mt-1 block text-xs text-muted-foreground">{formatApplicationDate(item.createdAt)}</time>
      {item.note && <p className="mt-2 whitespace-pre-wrap break-words text-sm">{item.note}</p>}
    </li>)}
      {onboardConfirmedAt && <li className="border-l-2 border-primary/25 pl-4">
        <p className="text-sm font-medium">{ONBOARDING_CONFIRMED_LABEL}</p>
        <time dateTime={onboardConfirmedAt} className="mt-1 block text-xs text-muted-foreground">{formatApplicationDate(onboardConfirmedAt)}</time>
      </li>}
    </ol>
  </section>;
}
