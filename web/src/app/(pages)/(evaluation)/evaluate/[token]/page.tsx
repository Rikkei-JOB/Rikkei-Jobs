import { EvaluationLinkEntry } from "@/app/components/evaluations/evaluation-link-entry";

export default async function EvaluationLinkPage({ params }: { params: Promise<{ token: string }> }) {
  const { token } = await params;
  return <EvaluationLinkEntry token={token} />;
}
