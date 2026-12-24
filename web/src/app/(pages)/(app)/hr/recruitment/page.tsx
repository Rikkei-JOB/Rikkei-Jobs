import { Suspense } from "react";
import { redirect } from "next/navigation";
import { HrRecruitmentJobList } from "@/app/components/recruitment/hr-recruitment-job-list";
import { HR_APPLICATION_LIST_PATH, parseOnboardingFilter } from "@/app/components/recruitment/application-navigation";
import { STATUS_LABEL } from "@/app/components/job/job-labels";
import { isApplicationStatus } from "@/config/application-status";

export default async function HrRecruitmentPage({ searchParams }: { searchParams: Promise<Record<string, string | string[] | undefined>> }) {
  const search = await searchParams;
  const query = new URLSearchParams();
  for (const key of ["status", "page", "q"]) if (typeof search[key] === "string") query.set(key, search[key]);
  if (typeof search.onboarding === "string" && parseOnboardingFilter(search.onboarding)) query.set("onboarding", search.onboarding);
  if (typeof search.jobId === "string" && search.jobId) {
    redirect(`/hr/recruitment/jobs/${encodeURIComponent(search.jobId)}${query.size ? `?${query}` : ""}`);
  }
  const status = query.get("status");
  if ((!status && query.has("onboarding")) || (isApplicationStatus(status) && !Object.hasOwn(STATUS_LABEL, status))) {
    redirect(`${HR_APPLICATION_LIST_PATH}?${query}`);
  }
  return <Suspense fallback={<p className="p-8">Đang tải…</p>}><HrRecruitmentJobList /></Suspense>;
}
