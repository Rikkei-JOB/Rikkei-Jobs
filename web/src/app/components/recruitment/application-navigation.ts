import { ONBOARDING_CONFIRMED_LABEL } from "@/config/application-status";
import type { OnboardingFilter } from "@/interface/hr-application";

export const HR_APPLICATION_LIST_PATH = "/hr/recruitment/applications";
export const HR_ONBOARDING_LABELS: Record<OnboardingFilter, string> = {
  PENDING: "Chờ xác nhận đi làm",
  CONFIRMED: ONBOARDING_CONFIRMED_LABEL,
};

export function parseOnboardingFilter(value: string | null): OnboardingFilter | undefined {
  return value === "PENDING" || value === "CONFIRMED" ? value : undefined;
}

/** Rebuild a local HR return URL from allowed paths and query fields. */
export function hrListReturnUrl(value: string | null) {
  const fallback = "/hr/recruitment";
  if (!value || !value.startsWith("/hr/recruitment") || value.includes("#") || value.includes("\\")) return fallback;
  const url = new URL(value, "https://internal.invalid");
  const isJob = /^\/hr\/recruitment\/jobs\/[0-9a-f-]{36}$/i.test(url.pathname);
  if (url.origin !== "https://internal.invalid" || (url.pathname !== fallback && url.pathname !== HR_APPLICATION_LIST_PATH && !isJob)) return fallback;
  const query = new URLSearchParams();
  const allowed = ["status", "page", "q"];
  if (url.pathname !== fallback || url.searchParams.has("jobId")) allowed.push("onboarding");
  if (isJob) allowed.push("jdStatus", "jdPage", "jdQ", "view", "minScore", "maxScore", "matchState");
  if (url.pathname === fallback) allowed.push("jobId");
  for (const [key, field] of url.searchParams) if (allowed.includes(key) && field) query.set(key, field);
  return `${url.pathname}${query.size ? `?${query}` : ""}`;
}
