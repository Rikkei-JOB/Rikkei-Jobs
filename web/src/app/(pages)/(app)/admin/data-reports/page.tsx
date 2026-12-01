import type { Metadata } from "next";
import { AdminReports } from "@/app/components/admin/admin-reports";

export const metadata: Metadata = { title: "Báo dữ liệu sai | Quản trị Rikkei Jobs" };

export default function AdminDataReportsPage() {
  return <AdminReports />;
}
