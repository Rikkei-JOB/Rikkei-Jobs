"use client";
import Link from "next/link";
import { InternshipDetail } from "@/app/components/internships/internship-detail";
export function HrInternDetail({ userId }: { userId: string }) {
  return (
    <div className="hr-page min-w-0 space-y-6">
      <Link
        href="/hr/interns"
        className="text-sm font-medium text-primary hover:underline"
      >
        ← Danh sách thực tập sinh
      </Link>
      <h1 className="text-2xl font-bold text-heading md:text-3xl">
        Chi tiết thực tập sinh
      </h1>
      <InternshipDetail key={userId} source={{ kind: "company", userId }} />
    </div>
  );
}
