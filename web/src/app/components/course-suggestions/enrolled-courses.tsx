"use client"

import { Alert } from "@/app/components/ui/alert"
import { Button } from "@/app/components/ui/button"
import { EnrollmentState } from "@/app/components/course-suggestions/enrollment-state"
import { isEvidencePending, useEnrollments } from "@/hooks/use-course-suggestions"
import { getErrorMessage } from "@/services/api"

/** Khối "Khoá đã ghi danh": lỗi tải chỉ hiện cục bộ, không chặn phần gợi ý phía trên. */
export function EnrolledCourses() {
  const enrollments = useEnrollments()

  function renderBody() {
    if (enrollments.isPending) {
      return <p role="status" className="text-sm text-muted-foreground">Đang tải khoá đã ghi danh…</p>
    }
    if (enrollments.isError) {
      return (
        <Alert variant="destructive" className="flex items-center justify-between gap-2">
          <span>{getErrorMessage(enrollments.error)}</span>
          <Button variant="outline" size="sm" onClick={() => enrollments.refetch()}>
            Thử lại
          </Button>
        </Alert>
      )
    }
    if (enrollments.data.length === 0) {
      return <p className="text-sm text-muted-foreground">Bạn chưa ghi danh khoá nào</p>
    }
    return (
      <ul className="space-y-3">
        {enrollments.data.map((record) => (
          <li
            key={record.id}
            className="flex flex-col gap-2 rounded-xl border bg-card p-4 sm:flex-row sm:items-center sm:justify-between"
          >
            <span className="min-w-0 break-words text-sm font-medium">{record.courseName}</span>
            <div className="flex flex-col gap-1.5">
              <EnrollmentState
                status={record.status}
                progress={record.progress}
                score={record.score}
              />
              {isEvidencePending(record) ? (
                <p className="text-xs text-muted-foreground">Chưa cập nhật chỉ số, thử lại sau</p>
              ) : null}
            </div>
          </li>
        ))}
      </ul>
    )
  }

  return (
    <section className="space-y-3">
      <h2 className="text-base font-semibold">Khoá đã ghi danh</h2>
      {renderBody()}
    </section>
  )
}
