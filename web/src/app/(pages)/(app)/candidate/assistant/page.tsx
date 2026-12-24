import { Suspense } from "react";
import type { Metadata } from "next";
import { AssistantView } from "@/app/components/assistant/assistant-view";

export const metadata: Metadata = { title: "Trợ lý AI | Rikkei Jobs" };

export default function AssistantPage() {
  return <Suspense fallback={<p className="p-8">Đang tải…</p>}><AssistantView /></Suspense>;
}
