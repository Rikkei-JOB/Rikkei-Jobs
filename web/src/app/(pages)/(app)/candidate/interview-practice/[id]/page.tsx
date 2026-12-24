import type { Metadata } from "next";
import { PracticeSession } from "@/app/components/interview-practice/practice-session";

export const metadata: Metadata = { title: "Luyện phỏng vấn | Rikkei Jobs" };

export default async function InterviewPracticeSessionPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <PracticeSession key={id} id={id} />;
}
