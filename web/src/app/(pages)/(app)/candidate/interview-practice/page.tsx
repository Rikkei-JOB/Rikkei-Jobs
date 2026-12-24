import type { Metadata } from "next";
import { PracticeHistory } from "@/app/components/interview-practice/practice-history";

export const metadata: Metadata = { title: "Luyện phỏng vấn | Rikkei Jobs" };

export default function InterviewPracticePage() {
  return <PracticeHistory />;
}
