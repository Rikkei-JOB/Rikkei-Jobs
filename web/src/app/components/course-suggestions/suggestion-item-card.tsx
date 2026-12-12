"use client"

import { useRef } from "react"
import { Button } from "@/app/components/ui/button"
import { EnrollmentState } from "@/app/components/course-suggestions/enrollment-state"
import { LevelRange } from "@/app/components/course-suggestions/level-range"
import { COURSE_LEVEL } from "@/config/course-level"
import {
  enrollErrorMessage,
  isEvidencePending,
  useEnroll,
  useEnrollments,
} from "@/hooks/use-course-suggestions"
import type { CourseOption, CourseSuggestionItem } from "@/interface/course-suggestions"

const numberFormat = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 })

interface SuggestionItemCardProps {
  item: CourseSuggestionItem
}

/** Thẻ một kỹ năng còn thiếu cùng các khoá học gợi ý và thao tác ghi danh. */
export function SuggestionItemCard({ item }: SuggestionItemCardProps) {
  const enroll = useEnroll()
  const enrollments = useEnrollments()
  // Chặn đồng bộ ngay trong handler: hai lần bấm trong cùng một nhịp (trước khi React cập nhật
  // trạng thái khoá nút) chỉ gửi đúng một request ghi danh.
  const submittingRef = useRef<string | null>(null)

  // Khoá đang được ghi danh (hoặc vừa ghi danh thành công) bởi thẻ này.
  const enrolledCourseId = enroll.variables?.lmsCourseId
  const failedCourseId = enroll.isError ? enroll.variables?.lmsCourseId : undefined

  function renderCourse(course: CourseOption) {
    const { enrollment } = course
    const locked =
      enrolledCourseId === course.lmsCourseId && (enroll.isPending || enroll.isSuccess)

    return (
      <li key={course.lmsCourseId} className="space-y-2 rounded-lg border bg-background p-3">
        <div className="space-y-1">
          <p className="break-words text-sm font-medium">{course.name}</p>
          <p className="break-words text-sm text-muted-foreground">{course.lessonHint}</p>
          <LevelRange from={course.levelFrom} to={course.levelTo} />
        </div>

        {enrollment === null ? (
          <div className="space-y-1.5">
            <Button
              size="sm"
              className="w-full sm:w-auto"
              aria-label={`Ghi danh khoá ${course.name}`}
              disabled={locked}
              onClick={() => {
                if (submittingRef.current !== null) return
                submittingRef.current = course.lmsCourseId
                enroll.mutate(
                  { lmsCourseId: course.lmsCourseId, skillId: item.skill.id },
                  { onSettled: () => { submittingRef.current = null } },
                )
              }}
            >
              Ghi danh
            </Button>
            {failedCourseId === course.lmsCourseId ? (
              <p role="alert" className="text-sm text-destructive">
                {enrollErrorMessage(enroll.error)}
              </p>
            ) : null}
          </div>
        ) : (
          <div className="space-y-1.5">
            <EnrollmentState
              status={enrollment.status}
              progress={enrollment.progress}
              score={enrollment.score}
            />
            {enrollment.skillId !== item.skill.id ? (
              <p className="text-xs text-muted-foreground">Đã ghi danh cho kỹ năng khác</p>
            ) : null}
            {enrollment.status === "COMPLETED" &&
            enrollments.data?.some(
              (record) => record.lmsCourseId === course.lmsCourseId && isEvidencePending(record),
            ) ? (
              <p className="text-xs text-muted-foreground">Chưa cập nhật chỉ số, thử lại sau</p>
            ) : null}
          </div>
        )}
      </li>
    )
  }

  return (
    <article className="space-y-3 rounded-xl border bg-card p-4">
      <header className="space-y-1">
        <h3 className="break-words text-base font-semibold">{item.skill.name}</h3>
        <p className="text-sm text-muted-foreground">Bậc hiện tại: {COURSE_LEVEL[item.level]}</p>
        <p className="text-sm text-muted-foreground">
          Hiện tại {numberFormat.format(item.current)} · Yêu cầu {numberFormat.format(item.required)}{" "}
          · Thiếu {numberFormat.format(item.gap)}
        </p>
      </header>

      {item.courses.length === 0 ? (
        <p className="text-sm text-muted-foreground">Chưa có khoá gợi ý</p>
      ) : (
        <ul className="space-y-3">{item.courses.map(renderCourse)}</ul>
      )}
    </article>
  )
}
