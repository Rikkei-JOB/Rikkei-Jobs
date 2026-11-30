export type EvaluationContext = "INTERNSHIP" | "INTERVIEW";

export interface ProfileEvaluationScore {
  skillCode: string;
  description: string;
  score: number;
  weight: number;
  comment: string | null;
}

export interface ProfileEvaluationResponse {
  evaluationId: string;
  mentorId: string;
  context: EvaluationContext;
  submittedAt: string;
  templateName: string;
  overallComment: string | null;
  scores: ProfileEvaluationScore[];
}
