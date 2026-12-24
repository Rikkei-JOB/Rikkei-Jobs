import type { Metadata } from "next";
import { AdminWeights } from "@/app/components/admin/admin-weights";

export const metadata: Metadata = { title: "Trọng số nguồn điểm | Quản trị Rikkei Jobs" };

export default function AdminScoreWeightsPage() {
  return <AdminWeights />;
}
