"use client";

import { useEffect, useRef, useState } from "react";
import { Menu } from "@base-ui/react/menu";
import { Ban, FileX2, MoreHorizontal } from "lucide-react";
import { create } from "zustand";
import { formatDay } from "@/app/components/evaluations/evaluation-task-parts";
import { ConfirmDialog } from "@/app/components/job/confirm-dialog";
import { FormDialog } from "@/app/components/profile/form-dialog";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { Textarea } from "@/app/components/ui/textarea";
import type { EvaluationTask } from "@/interface/evaluation";
import { getErrorMessage } from "@/services/api";
import { useCancelEvaluation } from "@/services/evaluation.service";

type CancelKind = "discard" | "cancel";

const TOAST_MS = 5_000;

type Toast = { variant: "success" | "destructive"; message: string };

/** Ở ngoài component để thông báo còn hiện khi dòng vừa hủy biến mất hoặc khi trang phiếu quay về danh sách. */
const useToast = create<{ toast: Toast | null }>(() => ({ toast: null }));

export function EvaluationToast() {
  const toast = useToast((state) => state.toast);
  useEffect(() => {
    if (!toast) return;
    const timer = setTimeout(() => useToast.setState({ toast: null }), TOAST_MS);
    return () => clearTimeout(timer);
  }, [toast]);
  return toast && (
    <Alert variant={toast.variant} className="fixed right-4 bottom-4 z-40 w-[calc(100%-2rem)] max-w-sm shadow-lg">{toast.message}</Alert>
  );
}

/** Menu "⋯" cùng hộp xác nhận, dùng ở danh sách và trang phiếu. */
export function EvaluationCancel({ task, disabled = false, onBefore, onFailed, onDone }: {
  task: EvaluationTask;
  disabled?: boolean;
  /** Chạy trước khi gọi API; trả false thì không hủy. */
  onBefore?(kind: CancelKind): Promise<boolean>;
  onFailed?(): void;
  onDone?(): void;
}) {
  const cancel = useCancelEvaluation();
  const [kind, setKind] = useState<CancelKind | null>(null);
  const [pending, setPending] = useState(false);
  // State chỉ đổi ở lần render sau, không kịp chặn cú bấm đúp.
  const busy = useRef(false);

  async function confirm(reason: string | null) {
    if (busy.current) return;
    busy.current = true;
    setPending(true);
    try {
      if (onBefore && !await onBefore(reason === null ? "discard" : "cancel")) {
        useToast.setState({ toast: { variant: "destructive", message: "Chưa lưu được nội dung vừa nhập nên chưa hủy. Kiểm tra lại phiếu rồi thử lại." } });
        return;
      }
      await cancel.mutateAsync({ task, reason });
      useToast.setState({ toast: { variant: "success", message: reason === null
        ? `Đã hủy bản nháp của ${task.candidateName}. Bạn có thể bắt đầu đánh giá lại.`
        : `Đã hủy đánh giá ${task.candidateName}.` } });
      onDone?.();
    } catch (cause) {
      useToast.setState({ toast: { variant: "destructive", message: getErrorMessage(cause, "Không hủy được phiếu. Vui lòng thử lại.") } });
      onFailed?.();
    } finally {
      busy.current = false;
      setPending(false);
      setKind(null);
    }
  }

  return (
    <>
      <TaskCancelMenu task={task} disabled={disabled || pending}
        onSelect={(next) => { useToast.setState({ toast: null }); setKind(next); }} />
      {kind === "discard" && <DiscardDraftDialog pending={pending} onConfirm={() => void confirm(null)} onClose={() => setKind(null)} />}
      {kind === "cancel" && (
        <CancelEvaluationDialog task={task} pending={pending} onConfirm={(reason) => void confirm(reason)} onClose={() => setKind(null)} />
      )}
    </>
  );
}

const REASON_LIMIT = 500;
const itemClass = "flex min-h-11 cursor-pointer items-center gap-2 rounded-md px-3 text-sm outline-none data-[highlighted]:bg-muted [&_svg]:size-4";

/** Hủy bản nháp chỉ có ở phiếu nháp. */
function TaskCancelMenu({ task, disabled, onSelect }: {
  task: EvaluationTask;
  disabled: boolean;
  onSelect(kind: CancelKind): void;
}) {
  return (
    <Menu.Root>
      <Menu.Trigger disabled={disabled} aria-label={`Thao tác khác: ${task.candidateName}, ${task.title}`}
        render={<Button type="button" variant="ghost" size="icon-lg" />}>
        <MoreHorizontal aria-hidden="true" />
      </Menu.Trigger>
      <Menu.Portal>
        <Menu.Positioner side="bottom" align="end" sideOffset={4} className="z-40">
          <Menu.Popup className="min-w-48 rounded-lg border bg-background p-1 shadow-md">
            {task.status === "DRAFT" && (
              <Menu.Item className={`${itemClass} text-[#92400E]`} onClick={() => onSelect("discard")}>
                <FileX2 aria-hidden="true" />Hủy bản nháp
              </Menu.Item>
            )}
            <Menu.Item className={`${itemClass} text-destructive`} onClick={() => onSelect("cancel")}>
              <Ban aria-hidden="true" />Hủy đánh giá
            </Menu.Item>
          </Menu.Popup>
        </Menu.Positioner>
      </Menu.Portal>
    </Menu.Root>
  );
}

function DiscardDraftDialog({ pending, onConfirm, onClose }: {
  pending: boolean;
  onConfirm(): void;
  onClose(): void;
}) {
  return (
    <ConfirmDialog title="Hủy bản nháp?" cancelLabel="Quay lại" confirmLabel="Hủy bản nháp" neutral pending={pending}
      description="Toàn bộ điểm số và nhận xét đã nhập sẽ bị xóa. Bạn vẫn có thể bắt đầu đánh giá lại từ đầu."
      onConfirm={onConfirm} onCancel={onClose} />
  );
}

function CancelEvaluationDialog({ task, pending, onConfirm, onClose }: {
  task: EvaluationTask;
  pending: boolean;
  onConfirm(reason: string): void;
  onClose(): void;
}) {
  const [reason, setReason] = useState("");
  const [touched, setTouched] = useState(false);
  const missing = !reason.trim();
  const showError = touched && missing;
  return (
    <FormDialog title="Hủy đánh giá?" onClose={() => { if (!pending) onClose(); }}>
      <form className="space-y-5" onSubmit={(event) => {
        event.preventDefault();
        setTouched(true);
        if (!missing && !pending) onConfirm(reason.trim());
      }}>
        <p className="text-sm text-muted-foreground">
          Phiếu này sẽ được chuyển vào danh sách Đã hủy và không còn được tính vào số lượng cần đánh giá. Bạn sẽ không thể tiếp tục chấm phiếu này.
        </p>
        <TaskSummary task={task} />
        <div>
          <label className="block text-sm font-semibold text-[var(--heading)]">
            Lý do hủy <span aria-hidden="true" className="text-destructive">*</span>
            <Textarea required className="mt-2 text-base font-normal sm:text-sm" rows={4} maxLength={REASON_LIMIT} value={reason}
              disabled={pending} aria-invalid={showError || undefined} aria-describedby="cancel-reason-hint"
              onBlur={() => setTouched(true)} onChange={(event) => setReason(event.target.value)} />
          </label>
          <p id="cancel-reason-hint" className="mt-1 flex justify-between gap-3 text-xs text-muted-foreground">
            <span role={showError ? "alert" : undefined} className={showError ? "font-medium text-destructive" : undefined}>
              {showError ? "Nhập lý do hủy." : "Bắt buộc, tối đa 500 ký tự."}
            </span>
            <span className="tabular-nums">{reason.length}/{REASON_LIMIT}</span>
          </p>
        </div>
        <div className="flex justify-end gap-3">
          <Button type="button" variant="outline" size="lg" disabled={pending} onClick={onClose}>Quay lại</Button>
          <Button type="submit" variant="destructive" size="lg" disabled={missing || pending}>{pending ? "Đang hủy…" : "Xác nhận hủy"}</Button>
        </div>
      </form>
    </FormDialog>
  );
}

/** Chi tiết việc đã hủy khi chưa từng có phiếu; có phiếu thì mở trang phiếu ở chế độ chỉ xem. */
export function CancelledTaskDialog({ task, onClose }: { task: EvaluationTask; onClose(): void }) {
  return (
    <FormDialog title="Phiếu đã hủy" onClose={onClose}>
      <div className="space-y-5">
        <TaskSummary task={task} />
        <p className="text-sm text-muted-foreground">Phiếu bị hủy trước khi bắt đầu chấm nên không có điểm và nhận xét.</p>
      </div>
    </FormDialog>
  );
}

function TaskSummary({ task }: { task: EvaluationTask }) {
  return (
    <dl className="space-y-3 rounded-xl bg-[var(--page-background)] p-4 text-sm [&_dd]:break-words [&_dd]:font-semibold [&_dt]:text-muted-foreground">
      <div><dt>Thực tập sinh</dt><dd>{task.candidateName}</dd></div>
      <div><dt>Đợt thực tập</dt><dd>{task.title}</dd></div>
      {task.cancelledAt && <div><dt>Ngày hủy</dt><dd>{formatDay(task.cancelledAt)}</dd></div>}
      {task.cancelReason && <div><dt>Lý do hủy</dt><dd className="whitespace-pre-wrap">{task.cancelReason}</dd></div>}
    </dl>
  );
}
