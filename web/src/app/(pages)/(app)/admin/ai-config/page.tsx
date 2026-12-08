import type { Metadata } from "next";
import { AdminAiConfig } from "@/app/components/admin/admin-ai-config";

export const metadata: Metadata = { title: "Cấu hình AI | Quản trị Rikkei Jobs" };

export default function AdminAiConfigPage() {
  return <AdminAiConfig />;
}
