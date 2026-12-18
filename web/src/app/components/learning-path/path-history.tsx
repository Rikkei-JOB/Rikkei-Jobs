"use client"

import { Button } from "@/app/components/ui/button"
import { useLearningPathHistory } from "@/hooks/use-learning-path"
import { getErrorMessage } from "@/services/api"

function formatDate(value: string) {
  return new Date(value).toLocaleDateString("vi-VN")
}

/** Lịch sử các lộ trình đã lưu trữ, chỉ để xem. */
export function PathHistory() {
  const history = useLearningPathHistory()

  function renderBody() {
    if (history.isPending) {
      return <p role="status" className="text-sm text-muted-foreground">Đang tải lịch sử…</p>
    }
    if (history.isError) {
      return (
        <div className="flex items-center justify-between gap-2 text-sm text-destructive">
          <span>{getErrorMessage(history.error)}</span>
          <Button variant="outline" size="sm" onClick={() => history.refetch()}>
            Thử lại
          </Button>
        </div>
      )
    }
    if (history.data.items.length === 0) {
      return <p className="text-sm text-muted-foreground">Chưa có lộ trình cũ</p>
    }
    return (
      <ul className="space-y-3">
        {history.data.items.map((item) => (
          <li key={item.id} className="space-y-1 rounded-lg border bg-card p-3 text-sm">
            <p className="break-words font-medium">{item.target.name ?? "Tin tuyển dụng"}</p>
            <p className="text-muted-foreground">
              Tạo {formatDate(item.createdAt)} · Lưu trữ {formatDate(item.archivedAt)}
            </p>
            <p>Mức sẵn sàng lúc tạo {item.readinessAtStart}%</p>
            <p>
              Hoàn thành {item.progress.done}/{item.progress.total} bước
            </p>
          </li>
        ))}
      </ul>
    )
  }

  return (
    <details className="space-y-3 rounded-xl border bg-card p-4">
      <summary className="cursor-pointer text-base font-semibold">Lịch sử lộ trình</summary>
      <div className="mt-3">{renderBody()}</div>
    </details>
  )
}
