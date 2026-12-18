"use client"

import Link from "next/link"
import { Alert } from "@/app/components/ui/alert"
import { Button } from "@/app/components/ui/button"
import { EnrolledCourses } from "@/app/components/course-suggestions/enrolled-courses"
import { SuggestionItemCard } from "@/app/components/course-suggestions/suggestion-item-card"
import {
  enrollErrorMessage,
  useCourseSuggestions,
  useRefreshEnrollments,
} from "@/hooks/use-course-suggestions"
import { isTargetNotSet } from "@/hooks/use-gap-analysis"
import { ApiError, getErrorMessage } from "@/services/api"

const GAP_PATH = "/candidate/gap-analysis"

/** Trang khoá học gợi ý: theo từng kỹ năng còn thiếu, ghi danh và cập nhật tiến độ từ LMS. */
export function CourseSuggestionsView() {
  const suggestions = useCourseSuggestions()
  const refresh = useRefreshEnrollments()

  function renderSuggestions() {
    if (suggestions.isPending) {
      return <p role="status" className="text-sm text-muted-foreground">Đang tải gợi ý…</p>
    }

    if (suggestions.isError) {
      const error = suggestions.error
      if (isTargetNotSet(error)) {
        return (
          <div role="status" className="space-y-2 rounded-xl border bg-card p-6 text-sm">
            <p className="font-medium">Bạn chưa chọn mục tiêu</p>
            <Link href={GAP_PATH} className="font-medium underline">
              Chọn mục tiêu
            </Link>
          </div>
        )
      }
      if (error instanceof ApiError && error.status === 404) {
        return <Alert variant="destructive">{getErrorMessage(error)}</Alert>
      }
      return (
        <Alert variant="destructive" className="flex items-center justify-between gap-2">
          <span>{getErrorMessage(error)}</span>
          <Button variant="outline" size="sm" onClick={() => suggestions.refetch()}>
            Thử lại
          </Button>
        </Alert>
      )
    }

    if (suggestions.data.items.length === 0) {
      return (
        <div role="status" className="space-y-2 rounded-xl border bg-card p-6 text-sm">
          <p>Bạn đã đạt mọi kỹ năng yêu cầu</p>
          <Link href={GAP_PATH} className="font-medium underline">
            Về phân tích kỹ năng
          </Link>
        </div>
      )
    }

    return (
      <div className="space-y-4">
        {suggestions.data.items.map((item) => (
          <SuggestionItemCard key={item.skill.id} item={item} />
        ))}
      </div>
    )
  }

  return (
    <div className="mx-auto w-full max-w-4xl space-y-6 px-4 py-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <h1 className="text-2xl font-semibold">Khoá học gợi ý</h1>
        <div className="flex flex-col gap-2 sm:flex-row">
          <Button variant="outline" className="w-full sm:w-auto" render={<Link href="/candidate/learning-path" />} nativeButton={false}>
            Xem lộ trình của tôi
          </Button>
          <Button
            variant="outline"
            className="w-full sm:w-auto"
            disabled={refresh.isPending}
            onClick={() => refresh.mutate()}
          >
            {refresh.isPending ? "Đang cập nhật…" : "Cập nhật tiến độ"}
          </Button>
        </div>
      </div>

      {refresh.isError ? (
        <Alert variant="destructive">{enrollErrorMessage(refresh.error)}</Alert>
      ) : null}

      {renderSuggestions()}

      <EnrolledCourses />
    </div>
  )
}
