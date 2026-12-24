"use client"

import { useRef } from "react"
import { cn } from "cn"
import { Button } from "@/app/components/ui/button"
import { EnrollmentState } from "@/app/components/course-suggestions/enrollment-state"
import { lmsCourseUrl } from "@/config/lms"
import { STEP_STATUS_CLASS, STEP_STATUS_LABEL } from "@/config/learning-step-status"
import { enrollErrorMessage, useEnroll } from "@/hooks/use-course-suggestions"
import type { PathStep } from "@/interface/learning-path"

/** Phần có thao tác (ghi danh, tiếp tục học); tách riêng để chế độ chỉ đọc không gọi hook của ứng viên. */
function StepActions({ step }: { step: PathStep }) {
  const { course, skill, enrollment, status } = step
  const enroll = useEnroll()
  // Chặn đồng bộ bấm đúp: hai click sát nhau chỉ gửi một request.
  const submittingRef = useRef(false)
  const locked = enroll.isPending || enroll.isSuccess
  const url = status === "DOING" ? lmsCourseUrl(course.lmsCourseId) : null

  return (
    <>
        {status === "TODO" && enrollment === null ? (
          <div className="space-y-1.5">
            <Button
              size="sm"
              className="w-full sm:w-auto"
              aria-label={`Ghi danh khoá ${course.name}`}
              disabled={locked}
              onClick={() => {
                if (submittingRef.current) return
                submittingRef.current = true
                enroll.mutate(
                  { lmsCourseId: course.lmsCourseId, skillId: skill.id },
                  { onSettled: () => { submittingRef.current = false } },
                )
              }}
            >
              Ghi danh
            </Button>
            {enroll.isError ? (
              <p role="alert" className="text-sm text-destructive">
                {enrollErrorMessage(enroll.error)}
              </p>
            ) : null}
          </div>
        ) : null}

        {status === "DOING" ? (
          url !== null ? (
            <a
              href={url}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-block text-sm font-medium text-primary underline underline-offset-2"
            >
              Tiếp tục học
            </a>
          ) : (
            <p className="text-xs text-muted-foreground">Học trên LMS rồi bấm Cập nhật tiến độ</p>
          )
        ) : null}
    </>
  )
}

/** Một hàng của dòng thời gian; mỗi hàng có trạng thái gửi ghi danh riêng. */
function StepRow({ step, isLast, readOnly = false }: { step: PathStep; isLast: boolean; readOnly?: boolean }) {
  const { course, skill, enrollment, status } = step

  return (
    <li className="relative flex gap-3 pb-6 last:pb-0">
      {!isLast ? (
        <span aria-hidden className="absolute left-4 top-8 -ml-px h-[calc(100%-2rem)] w-0.5 bg-border" />
      ) : null}
      <span className="relative z-10 flex size-8 shrink-0 items-center justify-center rounded-full border bg-background text-sm font-semibold">
        {step.order}
      </span>

      <div className="min-w-0 flex-1 space-y-2 rounded-lg border bg-card p-3">
        <div className="flex flex-wrap items-center gap-2">
          <h3 className="break-words text-sm font-semibold">{skill.name}</h3>
          {step.mandatory ? (
            <span className="rounded-full border border-border bg-muted px-2 py-0.5 text-xs font-medium">
              Bắt buộc
            </span>
          ) : null}
          <span
            className={cn(
              "inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold",
              STEP_STATUS_CLASS[status],
            )}
          >
            {STEP_STATUS_LABEL[status]}
          </span>
        </div>

        <div className="space-y-0.5">
          <p className="break-words text-sm font-medium">{course.name}</p>
          {course.lessonHint ? (
            <p className="break-words text-sm text-muted-foreground">{course.lessonHint}</p>
          ) : null}
        </div>

        {enrollment !== null ? (
          <EnrollmentState
            status={enrollment.status}
            progress={enrollment.progress}
            score={enrollment.score}
          />
        ) : null}

        {status === "DONE" && step.doneAt ? (
          <p className="text-xs text-muted-foreground">
            Hoàn thành ngày {new Date(step.doneAt).toLocaleDateString("vi-VN")}
          </p>
        ) : null}

        {readOnly ? null : <StepActions step={step} />}
      </div>
    </li>
  )
}

/** Dòng thời gian các bước của lộ trình theo thứ tự, kèm trạng thái và thao tác. */
export function PathSteps({ steps, readOnly = false }: { steps: PathStep[]; readOnly?: boolean }) {
  const sorted = [...steps].sort((a, b) => a.order - b.order)

  return (
    <ol className="space-y-0">
      {sorted.map((step, index) => (
        <StepRow key={step.order} step={step} isLast={index === sorted.length - 1} readOnly={readOnly} />
      ))}
    </ol>
  )
}
