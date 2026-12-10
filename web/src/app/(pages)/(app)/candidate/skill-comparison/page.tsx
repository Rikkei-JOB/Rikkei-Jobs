import type { Metadata } from "next";
import { SkillComparisonView } from "@/app/components/skill-comparison/skill-comparison-view";
import { TaskBanner } from "@/app/components/ui/task-banner";

export const metadata: Metadata = { title: "So sánh năng lực | Rikkei Jobs" };

/** Trang so sánh điểm tự đánh giá với kết quả đo đã xác minh của ứng viên (DG-02). */
export default function CandidateSkillComparisonPage() {
  return (
    <div className="ptit-page candidate-brand max-w-6xl">
      <TaskBanner
        eyebrow="Đánh giá năng lực"
        title="So sánh tự đánh giá với kết quả đo"
        description="Xem điểm tự đánh giá của bạn lệch bao nhiêu so với điểm đã được đo."
        illustration="dashboard"
      />
      <SkillComparisonView />
    </div>
  );
}
