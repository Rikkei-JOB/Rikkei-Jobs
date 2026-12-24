import type { Metadata } from "next";
import { MentorEvaluationForm } from "@/app/components/evaluations/mentor-evaluation-form";

export const metadata: Metadata = { title: "Phiếu đánh giá | Rikkei Jobs" };

export default async function MentorEvaluationPage({ params }: { params: Promise<{ evaluationId: string }> }) {
  const { evaluationId } = await params;
  return <MentorEvaluationForm key={evaluationId} evaluationId={evaluationId} />;
}
