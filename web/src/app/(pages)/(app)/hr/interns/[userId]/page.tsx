import { HrInternDetail } from "@/app/components/hr-dashboard/hr-intern-detail";
export default async function Page({
  params,
}: {
  params: Promise<{ userId: string }>;
}) {
  const { userId } = await params;
  return <HrInternDetail userId={userId} />;
}
