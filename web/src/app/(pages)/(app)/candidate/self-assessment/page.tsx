import * as React from "react";
import type { Metadata } from "next";
import { SelfAssessmentView } from "@/app/components/self-assessment/self-assessment-view";
import { TaskBanner } from "@/app/components/ui/task-banner";

export const metadata: Metadata = { title: "Tự đánh giá | Rikkei Jobs" };

/** Trang tự đánh giá năng lực kỹ năng của ứng viên (DG-02). */
export default function CandidateSelfAssessmentPage() {
  return (
    <div className="ptit-page candidate-brand max-w-6xl">
      <TaskBanner
        eyebrow="Đánh giá năng lực"
        title="Tự đánh giá kỹ năng"
        description="Chấm điểm kỹ năng của bạn rồi so với kết quả đo của mentor và bài thi."
        illustration="applications"
      />
      <React.Suspense
        fallback={
          <p
            role="status"
            className="rounded-xl border border-[var(--surface-border)] bg-[var(--surface)] p-6 text-sm text-[var(--text-muted)]"
          >
            Đang tải khung tự đánh giá…
          </p>
        }
      >
        <SelfAssessmentView />
      </React.Suspense>
    </div>
  );
}
