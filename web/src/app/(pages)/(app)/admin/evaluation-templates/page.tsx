import type { Metadata } from "next";
import { AdminTemplates } from "@/app/components/admin/admin-templates";

export const metadata: Metadata = { title: "Mẫu phiếu đánh giá | Quản trị Rikkei Jobs" };

export default function AdminEvaluationTemplatesPage() {
  return <AdminTemplates />;
}
