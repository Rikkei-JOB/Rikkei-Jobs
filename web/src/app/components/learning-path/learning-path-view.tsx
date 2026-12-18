"use client"

import { useRef } from "react"
import Link from "next/link"
import { Alert } from "@/app/components/ui/alert"
import { Button } from "@/app/components/ui/button"
import { PathHistory } from "@/app/components/learning-path/path-history"
import { PathProgress } from "@/app/components/learning-path/path-progress"
import { PathSteps } from "@/app/components/learning-path/path-steps"
import { ReadinessCircle } from "@/app/components/learning-path/readiness-circle"
import { SkillRadar } from "@/app/components/learning-path/skill-radar"
import { UncoveredSkills } from "@/app/components/learning-path/uncovered-skills"
import { enrollErrorMessage, useRefreshEnrollments } from "@/hooks/use-course-suggestions"
import { isTargetNotSet } from "@/hooks/use-gap-analysis"
import {
  createPathErrorMessage,
  isPathNotFound,
  useCreateLearningPath,
  useLearningPath,
} from "@/hooks/use-learning-path"
import { getErrorMessage } from "@/services/api"

const GAP_PATH = "/candidate/gap-analysis"
const DEFAULT_TARGET_NAME = "Tin tuyển dụng"

/** Trang lộ trình học: tiến độ, radar, các bước, kỹ năng chưa có khoá và lịch sử. */
export function LearningPathView() {
  const path = useLearningPath()
  const create = useCreateLearningPath()
  const refresh = useRefreshEnrollments()
  // Chặn đồng bộ bấm đúp: hai click sát nhau chỉ gửi một request tạo lộ trình.
  const creatingRef = useRef(false)

  function handleCreate() {
    if (creatingRef.current) return
    creatingRef.current = true
    create.mutate(undefined, {
      onSettled: () => {
        creatingRef.current = false
      },
    })
  }

  function renderCreateError() {
    return create.isError ? (
      <p role="alert" className="text-sm text-destructive">
        {createPathErrorMessage(create.error)}
      </p>
    ) : null
  }

  function renderBody() {
    if (path.isPending) {
      return <p role="status" className="text-sm text-muted-foreground">Đang tải lộ trình…</p>
    }

    if (path.isError) {
      const error = path.error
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
      if (isPathNotFound(error)) {
        return (
          <>
            <div className="space-y-3 rounded-xl border bg-card p-6 text-sm">
              <p className="font-medium">Bạn chưa có lộ trình học</p>
              <Button disabled={create.isPending} onClick={handleCreate}>
                Tạo lộ trình
              </Button>
              {renderCreateError()}
            </div>
            <PathHistory />
          </>
        )
      }
      return (
        <Alert variant="destructive" className="flex items-center justify-between gap-2">
          <span>{getErrorMessage(error)}</span>
          <Button variant="outline" size="sm" onClick={() => path.refetch()}>
            Thử lại
          </Button>
        </Alert>
      )
    }

    const data = path.data
    const completed = data.progress.percent === 100
    const missing = data.radar?.filter((r) => r.current < r.required) ?? []

    return (
      <>
        <h2 className="break-words text-lg font-semibold">
          {data.target.name ?? DEFAULT_TARGET_NAME}
        </h2>

        <div className="grid gap-6 sm:grid-cols-2 sm:items-center">
          <ReadinessCircle current={data.readiness.current} atStart={data.readiness.atStart} />
          <PathProgress
            done={data.progress.done}
            total={data.progress.total}
            percent={data.progress.percent}
          />
        </div>

        <div className="space-y-2">
          <Button variant="outline" disabled={refresh.isPending} onClick={() => refresh.mutate()}>
            {refresh.isPending ? "Đang cập nhật…" : "Cập nhật tiến độ"}
          </Button>
          {refresh.isError ? (
            <p role="alert" className="text-sm text-destructive">
              {enrollErrorMessage(refresh.error)}
            </p>
          ) : null}
        </div>

        {data.synced === false ? (
          <Alert>Chưa đồng bộ được với LMS, tiến độ có thể chưa mới nhất</Alert>
        ) : null}

        <SkillRadar data={data.radar} />
        <PathSteps steps={data.steps} />
        <UncoveredSkills items={data.uncovered} />

        {completed ? (
          <div role="status" className="space-y-3 rounded-xl border bg-card p-4 text-sm">
            <p className="font-semibold">Bạn đã hoàn thành lộ trình</p>
            {data.readiness.current === null ? (
              <p>Chưa tính được mức sẵn sàng hiện tại, vui lòng thử lại sau</p>
            ) : data.readiness.current < 100 ? (
              <>
                <p>Bạn vẫn còn kỹ năng chưa đạt mức yêu cầu</p>
                {missing.length > 0 ? (
                  <ul className="list-disc space-y-1 pl-5">
                    {missing.map((r) => (
                      <li key={r.skill.id} className="break-words">
                        {r.skill.name}
                      </li>
                    ))}
                  </ul>
                ) : null}
                <Button disabled={create.isPending} onClick={handleCreate}>
                  Tạo lộ trình mới
                </Button>
                {renderCreateError()}
              </>
            ) : null}
          </div>
        ) : null}

        <PathHistory />
      </>
    )
  }

  return (
    <div className="mx-auto w-full max-w-4xl space-y-6 px-4 py-6">
      <h1 className="text-2xl font-semibold">Lộ trình của tôi</h1>
      {renderBody()}
    </div>
  )
}
