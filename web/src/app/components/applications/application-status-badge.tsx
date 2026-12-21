import { APPLICATION_STATUS, ONBOARDING_CONFIRMED_LABEL } from "@/config/application-status";
import type { ApplicationStatus } from "@/interface/application";

export function ApplicationStatusBadge({ status, onboardConfirmedAt }: { status: ApplicationStatus; onboardConfirmedAt?: string | null }) {
  const appearance = APPLICATION_STATUS[status];
  const label = status === "HIRED" && onboardConfirmedAt ? ONBOARDING_CONFIRMED_LABEL : appearance.label;
  return <span className={`inline-flex items-center rounded-full border px-3 py-1 text-xs font-medium ${appearance.className}`}>{label}</span>;
}
