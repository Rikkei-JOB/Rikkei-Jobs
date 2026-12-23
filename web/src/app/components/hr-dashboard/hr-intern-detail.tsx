"use client";
import Link from "next/link";
import { ArrowLeft } from "lucide-react";
import { InternshipDetail } from "@/app/components/internships/internship-detail";
export function HrInternDetail({ userId }: { userId: string }) {
  return (
    <div className="hr-page min-w-0 space-y-6">
      <Link
        href="/hr/interns"
        className="inline-flex min-h-11 items-center gap-2 text-sm font-medium text-primary hover:underline"
      >
        <ArrowLeft className="size-4" aria-hidden="true" />
        Danh sách thực tập sinh
      </Link>
      <InternshipDetail key={userId} source={{ kind: "company", userId }} />
    </div>
  );
}
