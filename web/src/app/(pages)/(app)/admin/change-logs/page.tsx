import type { Metadata } from "next";
import { AdminChangeLogs } from "@/app/components/admin/admin-change-logs";

export const metadata: Metadata = { title: "Lịch sử thay đổi | Quản trị Rikkei Jobs" };

export default function AdminChangeLogsPage() {
  return <AdminChangeLogs />;
}
