import type { Metadata } from "next";
import { Suspense } from "react";
import { StaffUpskilling } from "@/app/components/upskilling/staff-upskilling";

export const metadata: Metadata = { title: "Đào tạo bổ sung | Rikkei Jobs" };

export default function Page() {
  return (
    <Suspense fallback={<p role="status" className="p-6">Đang tải màn đào tạo bổ sung…</p>}>
      <StaffUpskilling />
    </Suspense>
  );
}
