import * as React from "react"
import type { Metadata } from "next"
import { GapAnalysisView } from "@/app/components/gap-analysis/gap-analysis-view"

export const metadata: Metadata = { title: "Phân tích kỹ năng | Rikkei Jobs" }

export default function GapAnalysisPage() {
  return (
    <React.Suspense
      fallback={<p role="status" className="px-4 py-6 text-sm text-muted-foreground">Đang tải...</p>}
    >
      <GapAnalysisView />
    </React.Suspense>
  )
}
