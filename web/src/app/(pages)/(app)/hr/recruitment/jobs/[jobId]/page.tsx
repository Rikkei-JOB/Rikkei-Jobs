import { Suspense } from "react";
import { HrApplicationList } from "@/app/components/recruitment/hr-application-list";
export default async function HrJobApplicationsPage({ params }: { params: Promise<{ jobId: string }> }) {
  const { jobId } = await params;
  return <Suspense fallback={<p className="p-8">Đang tải…</p>}><HrApplicationList key={jobId} jobId={jobId} /></Suspense>;
}
