"use client";

import Link from "next/link";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { useAuthStore } from "@/hooks/use-auth-store";
import { useEvaluationTasks } from "@/services/evaluation.service";

export function MentorOverview() {
  const name = useAuthStore(state => state.user?.fullName?.trim());
  const { data } = useEvaluationTasks("INTERNSHIP");

  return (
    <div className="hr-page">
      <TaskBanner title={name ? "Chào " + name : "Tổng quan"} eyebrow="Mentor"
        description="Xem và gửi phiếu đánh giá cho thực tập sinh bạn phụ trách." illustration="interns" compact />
      <section className="hr-surface space-y-3">
        <h2 className="text-lg font-semibold">Đánh giá thực tập</h2>
        {data && <p className="text-sm text-muted-foreground">Còn {data.remaining} phiếu chưa gửi.</p>}
        <Link href="/mentor/evaluations" className="inline-flex min-h-11 items-center font-semibold text-primary hover:underline">
          Xem phiếu đánh giá
        </Link>
      </section>
    </div>
  );
}
