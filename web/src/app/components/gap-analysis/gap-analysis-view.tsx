"use client"

import * as React from "react"
import Link from "next/link"
import { useRouter, useSearchParams } from "next/navigation"
import { Alert } from "@/app/components/ui/alert"
import { Button } from "@/app/components/ui/button"
import { GapTable } from "@/app/components/gap-analysis/gap-table"
import { PreviewBanner } from "@/app/components/gap-analysis/preview-banner"
import { ReadinessBar } from "@/app/components/gap-analysis/readiness-bar"
import { TargetPicker } from "@/app/components/gap-analysis/target-picker"
import {
  isTargetNotSet,
  useGapAnalysis,
  useMyTarget,
  useSetTarget,
  useTargetPositions,
} from "@/hooks/use-gap-analysis"
import { ApiError, getErrorMessage } from "@/services/api"

const BASE_PATH = "/candidate/gap-analysis"

/** Trang phân tích khoảng thiếu kỹ năng: chọn mục tiêu, xem mức sẵn sàng và bảng kỹ năng thiếu. */
export function GapAnalysisView() {
  const router = useRouter()
  const searchParams = useSearchParams()
  const jobId = searchParams.get("jobId")
  const preview = Boolean(jobId)

  const positions = useTargetPositions()
  const target = useMyTarget()
  const analysis = useGapAnalysis(jobId ?? undefined)
  const setTarget = useSetTarget()

  const currentPositionId = target.data?.type === "POSITION" ? target.data.id : null
  const savedJob = !preview && target.data?.type === "JOB" ? target.data : null

  // Thoát chế độ xem thử: bỏ ?jobId khỏi URL.
  const leavePreview = () => router.replace(BASE_PATH)

  // Chỉ nút "Đặt làm mục tiêu" mới gọi PUT; xem thử không bao giờ gọi.
  const handleSetTarget = () => {
    if (!jobId) return
    setTarget.mutate({ jobId }, { onSuccess: leavePreview })
  }

  const refreshing = analysis.isFetching && analysis.data !== undefined

  function renderResult() {
    if (analysis.isPending) {
      return <p role="status" className="text-sm text-muted-foreground">Đang phân tích…</p>
    }

    if (analysis.isError) {
      const error = analysis.error
      if (isTargetNotSet(error)) {
        return (
          <div role="status" className="rounded-xl border bg-card p-6 text-sm">
            Bạn chưa chọn mục tiêu. Hãy chọn một vị trí ở trên để xem khoảng thiếu kỹ năng.
          </div>
        )
      }
      if (error instanceof ApiError && error.status === 404) {
        return (
          <Alert variant="destructive" className="space-y-2">
            <p>{getErrorMessage(error)}</p>
            {preview ? (
              <Link href={BASE_PATH} className="font-medium underline">
                Quay lại phân tích mục tiêu
              </Link>
            ) : (
              <p>Mục tiêu đã lưu không còn khả dụng. Hãy chọn một vị trí mục tiêu khác ở trên.</p>
            )}
          </Alert>
        )
      }
      return (
        <Alert variant="destructive" className="flex items-center justify-between gap-2">
          <span>{getErrorMessage(error)}</span>
          <Button variant="outline" size="sm" onClick={() => analysis.refetch()}>
            Thử lại
          </Button>
        </Alert>
      )
    }

    const { readiness, items } = analysis.data
    // Chỉ hiện khi đã lưu mục tiêu và không ở chế độ xem thử ?jobId=.
    const suggestionsLink =
      !preview && target.data ? (
        <Button
          variant="outline"
          size="sm"
          render={<Link href="/candidate/course-suggestions" />}
          nativeButton={false}
        >
          Xem khoá học gợi ý
        </Button>
      ) : null
    return (
      <div className="space-y-4">
        <ReadinessBar value={readiness} />
        {items.length === 0 ? suggestionsLink : null}
        {items.length === 0 ? (
          <div role="status" className="rounded-xl border bg-card p-6 text-sm">
            {readiness >= 100
              ? "Bạn đã đạt mọi kỹ năng yêu cầu"
              : "Mục tiêu này chưa có kỹ năng yêu cầu"}
          </div>
        ) : (
          <section className="space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-base font-semibold">Kỹ năng còn thiếu</h2>
              {suggestionsLink}
            </div>
            <GapTable items={items} />
          </section>
        )}
      </div>
    )
  }

  return (
    <div className="mx-auto w-full max-w-4xl space-y-6 px-4 py-6">
      <h1 className="text-2xl font-semibold">Phân tích khoảng thiếu kỹ năng</h1>

      {positions.data ? (
        <TargetPicker
          positions={positions.data}
          currentPositionId={currentPositionId}
          onChosen={leavePreview}
        />
      ) : null}
      {positions.isError ? (
        <Alert variant="destructive" className="flex items-center justify-between gap-2">
          <span>{getErrorMessage(positions.error)}</span>
          <Button variant="outline" size="sm" onClick={() => positions.refetch()}>
            Thử lại
          </Button>
        </Alert>
      ) : null}

      {savedJob ? (
        <p className="text-sm text-muted-foreground">
          Mục tiêu hiện tại: JD {savedJob.name ?? "không còn khả dụng"}
        </p>
      ) : null}

      {preview && analysis.data ? (
        <PreviewBanner
          jobName={analysis.data.target.name}
          busy={setTarget.isPending}
          error={setTarget.isError ? getErrorMessage(setTarget.error) : null}
          onSetTarget={handleSetTarget}
        />
      ) : null}

      <div aria-busy={refreshing ? "true" : undefined} className={refreshing ? "opacity-60" : undefined}>
        {renderResult()}
      </div>
    </div>
  )
}
