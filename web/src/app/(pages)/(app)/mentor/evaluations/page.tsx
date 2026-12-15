import type { Metadata } from "next";
import { EvaluationTaskList } from "@/app/components/evaluations/evaluation-task-list";

export const metadata: Metadata = { title: "Cần đánh giá | Rikkei Jobs" };

export default function MentorEvaluationsPage() {
  return <EvaluationTaskList />;
}
