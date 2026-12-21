import { Suspense } from "react";
import { HrApplicationList } from "@/app/components/recruitment/hr-application-list";

export default function HrCompanyApplicationsPage() {
  return <Suspense fallback={<p className="p-8">Đang tải…</p>}><HrApplicationList /></Suspense>;
}
