import * as React from "react"
import type { Metadata } from "next"
import { LearningPathView } from "@/app/components/learning-path/learning-path-view"

export const metadata: Metadata = { title: "Lộ trình của tôi | Rikkei Jobs" }

export default function LearningPathPage() {
  return (
    <React.Suspense
      fallback={<p role="status" className="px-4 py-6 text-sm text-muted-foreground">Đang tải...</p>}
    >
      <LearningPathView />
    </React.Suspense>
  )
}
