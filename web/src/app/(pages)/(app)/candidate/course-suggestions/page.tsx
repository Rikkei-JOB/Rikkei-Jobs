import * as React from "react"
import type { Metadata } from "next"
import { CourseSuggestionsView } from "@/app/components/course-suggestions/course-suggestions-view"

export const metadata: Metadata = { title: "Khoá học gợi ý | Rikkei Jobs" }

export default function CourseSuggestionsPage() {
  return (
    <React.Suspense
      fallback={<p role="status" className="px-4 py-6 text-sm text-muted-foreground">Đang tải...</p>}
    >
      <CourseSuggestionsView />
    </React.Suspense>
  )
}
