import { Suspense } from "react";
import { redirect } from "next/navigation";
import { HrRecruitmentJobList } from "@/app/components/recruitment/hr-recruitment-job-list";
export default async function HrRecruitmentPage({ searchParams }: { searchParams: Promise<Record<string, string | string[] | undefined>> }) {
  const search = await searchParams;
  if (typeof search.jobId === "string" && search.jobId) {
    const query = new URLSearchParams();
    for (const key of ["status", "page", "q"]) if (typeof search[key] === "string") query.set(key, search[key]);
    redirect(`/hr/recruitment/jobs/${encodeURIComponent(search.jobId)}${query.size ? `?${query}` : ""}`);
  }
  return <Suspense fallback={<p className="p-8">Đang tải…</p>}><HrRecruitmentJobList /></Suspense>;
}
