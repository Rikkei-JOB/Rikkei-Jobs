"use client";

import { Dialog } from "@base-ui/react/dialog";
import { PathProgress } from "@/app/components/learning-path/path-progress";
import { PathSteps } from "@/app/components/learning-path/path-steps";
import { ReadinessCircle } from "@/app/components/learning-path/readiness-circle";
import { Button } from "@/app/components/ui/button";
import { useUpskillingFilters } from "@/app/components/upskilling/use-upskilling-filters";
import { useCandidateLearningPath, useUpskillingList } from "@/hooks/use-upskilling";
import { ApiError, getErrorMessage } from "@/services/api";

/** Ngăn kéo bên phải: lộ trình học ACTIVE đã lưu của ứng viên đang chọn, chỉ đọc. */
export function CandidatePathDrawer() {
  const { filters, page, candidateId, selectCandidate } = useUpskillingFilters();
  const list = useUpskillingList(filters, page);
  const path = useCandidateLearningPath(candidateId);

  const row = list.data?.items.find((r) => r.candidate.userId === candidateId);
  const title = row?.candidate.fullName?.trim() || "Ứng viên";
  const notFound = path.error instanceof ApiError && path.error.status === 404;

  return (
    <Dialog.Root
      open={candidateId !== null}
      onOpenChange={(open) => {
        if (!open) selectCandidate(null);
      }}
    >
      <Dialog.Portal>
        <Dialog.Backdrop className="fixed inset-0 z-50 bg-slate-900/50 backdrop-blur-[1px]" />
        <Dialog.Popup className="fixed inset-y-0 right-0 z-50 flex w-full max-w-lg flex-col overflow-hidden border-l border-border bg-white shadow-[0_24px_80px_rgb(15_23_42/0.20)]">
          <div className="flex items-start justify-between gap-3 border-b border-border p-4">
            <div className="min-w-0 space-y-1">
              <Dialog.Title className="break-words text-lg font-bold text-heading">{title}</Dialog.Title>
              <Dialog.Description className="text-sm text-muted-foreground">
                Lộ trình học đã lưu của ứng viên (chỉ xem).
              </Dialog.Description>
            </div>
            <Dialog.Close
              className="inline-flex min-h-9 shrink-0 cursor-pointer items-center justify-center rounded-lg border border-border bg-[#F1F5F9] px-3 py-1.5 text-sm font-semibold text-heading hover:bg-[#E2E8F0]"
            >
              Đóng
            </Dialog.Close>
          </div>

          <div className="flex-1 space-y-4 overflow-y-auto p-4">
            {path.isPending && candidateId !== null ? (
              <div role="status" aria-live="polite" className="space-y-2">
                <span className="sr-only">Đang tải lộ trình học…</span>
                {[0, 1, 2].map((i) => (
                  <div key={i} aria-hidden="true" className="h-16 animate-pulse rounded-lg border border-border bg-muted" />
                ))}
              </div>
            ) : notFound ? (
              <p className="rounded-xl border border-dashed border-border p-6 text-center text-sm text-muted-foreground">
                Ứng viên chưa có lộ trình học
              </p>
            ) : path.isError ? (
              <div
                role="alert"
                className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-destructive/30 bg-destructive/5 p-4 text-sm"
              >
                <span>{getErrorMessage(path.error, "Không tải được lộ trình học.")}</span>
                <Button type="button" variant="outline" size="sm" onClick={() => void path.refetch()} disabled={path.isFetching}>
                  Thử lại
                </Button>
              </div>
            ) : path.data ? (
              <>
                <p className="break-words text-sm font-medium">
                  Mục tiêu: {path.data.target.name ?? "Theo tin tuyển dụng"}
                </p>
                <ReadinessCircle current={path.data.readiness.current} atStart={path.data.readiness.atStart} />
                <PathProgress
                  done={path.data.progress.done}
                  total={path.data.progress.total}
                  percent={path.data.progress.percent}
                />
                <PathSteps steps={path.data.steps} readOnly />
              </>
            ) : null}
          </div>
        </Dialog.Popup>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
