import type { Metadata } from "next";
import { AdminAiLogs } from "@/app/components/admin/admin-ai-logs";

export const metadata: Metadata = { title: "Nhật ký AI | Quản trị Rikkei Jobs" };

export default function AdminAiLogsPage() {
  return <AdminAiLogs />;
}
