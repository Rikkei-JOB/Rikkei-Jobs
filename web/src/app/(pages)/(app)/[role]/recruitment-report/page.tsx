import { notFound } from "next/navigation";
import { RecruitmentReportPage } from "@/app/components/recruitment/recruitment-report-page";

export default async function Page({ params }: { params: Promise<{ role: string }> }) {
  const { role } = await params;
  if (role !== "hr" && role !== "staff") notFound();
  return <RecruitmentReportPage staff={role === "staff"} />;
}
