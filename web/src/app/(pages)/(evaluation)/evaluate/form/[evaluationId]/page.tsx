import { InternshipEvaluationForm } from "@/app/components/evaluations/internship-evaluation-form";

export default async function EvaluationFormPage({ params }: { params: Promise<{ evaluationId: string }> }) {
  const { evaluationId } = await params;
  return <InternshipEvaluationForm evaluationId={evaluationId} />;
}
