"use client";

import { Suspense, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { ClipboardCheck } from "lucide-react";
import { CancelEvaluationDialog, CancelledTaskDialog, DiscardDraftDialog, TaskCancelMenu, type CancelKind } from "@/app/components/evaluations/evaluation-task-cancel";
import { formatDay, isOpenTask, PersonAvatar, TaskDue } from "@/app/components/evaluations/evaluation-task-parts";
import { isPastDay } from "@/app/components/mentor/mentor-utils";
import { FormDialog } from "@/app/components/profile/form-dialog";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { TaskBanner } from "@/app/components/ui/task-banner";
import type { EvaluationTask, EvaluationTaskStatus } from "@/interface/evaluation";
import { getErrorMessage } from "@/services/api";
import { evaluationService, useCancelEvaluation, useEvaluationTasks, useOpenEvaluationTask } from "@/services/evaluation.service";
import "@/app/components/mentor/mentor.css";

const STATUS: Record<EvaluationTaskStatus, { label: string; tone: string; action: string }> = {
  TODO: { label: "Chưa làm", tone: "review", action: "Bắt đầu" },
  DRAFT: { label: "Nháp", tone: "pending", action: "Tiếp tục" },
  SUBMITTED: { label: "Đã gửi", tone: "pass", action: "Xem phiếu" },
  CANCELLED: { label: "Đã hủy", tone: "muted", action: "Xem chi tiết" },
};

type View = "todo" | "sent" | "cancelled";

const EMPTY: Record<View, string> = {
  todo: "Không còn phiếu cần làm.",
  sent: "Chưa có phiếu nào đã gửi.",
  cancelled: "Chưa có phiếu nào đã hủy.",
};

const PAGE_SIZE = 20;
const TOAST_MS = 5_000;

const taskKey = (task: EvaluationTask) => `${task.userId}:${task.batchId}`;

export function EvaluationTaskList() {
  return <Suspense fallback={null}><EvaluationTaskListContent /></Suspense>;
}

function EvaluationTaskListContent() {
  const params = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();
  const open = useOpenEvaluationTask();
  const [limit, setLimit] = useState(PAGE_SIZE);
  const [choosing, setChoosing] = useState<EvaluationTask | null>(null);
  const cancel = useCancelEvaluation();
  // isPending chỉ đổi ở lần render sau, không kịp chặn cú bấm đúp.
  const cancelBusy = useRef(false);
  const [cancelling, setCancelling] = useState<{ task: EvaluationTask; kind: CancelKind } | null>(null);
  const [viewing, setViewing] = useState<EvaluationTask | null>(null);
  const [toast, setToast] = useState<{ variant: "success" | "destructive"; message: string } | null>(null);
  useEffect(() => {
    if (!toast) return;
    const timer = setTimeout(() => setToast(null), TOAST_MS);
    return () => clearTimeout(timer);
  }, [toast]);

  const { data, error, isPending, refetch } = useEvaluationTasks("INTERNSHIP");
  const all = data?.items ?? [];
  const batches = new Map(all.flatMap((task) => task.batchId ? [[task.batchId, task.title] as const] : []));
  const requestedBatch = params.get("batch") ?? "";
  const batch = batches.has(requestedBatch) ? requestedBatch : "";
  const inBatch = batch ? all.filter((task) => task.batchId === batch) : all;
  // Việc cần làm: hạn gần nhất (kể cả quá hạn) lên đầu. Đã gửi: hạn mới nhất lên đầu. Chưa có hạn luôn ở cuối.
  const todo = inBatch.filter((task) => isOpenTask(task.status))
    .sort((a, b) => (a.dueAt ?? "9999").localeCompare(b.dueAt ?? "9999"));
  const sent = inBatch.filter((task) => task.status === "SUBMITTED")
    .sort((a, b) => (b.dueAt ?? "").localeCompare(a.dueAt ?? ""));
  const overdue = todo.filter((task) => task.dueAt && isPastDay(task.dueAt)).length;
  const cancelled = inBatch.filter((task) => task.status === "CANCELLED")
    .sort((a, b) => (b.cancelledAt ?? "").localeCompare(a.cancelledAt ?? ""));
  // Phiếu đã hủy không tính vào tiến độ của đợt.
  const counted = todo.length + sent.length;
  const requestedView = params.get("view");
  const view: View = requestedView === "sent" || requestedView === "cancelled" ? requestedView : "todo";
  const closed = view === "cancelled" ? cancelled : sent;
  const items = view === "todo" ? todo : closed.slice(0, limit);

  function navigate(batchId: string, nextView: View) {
    const next = new URLSearchParams();
    if (batchId) next.set("batch", batchId);
    if (nextView !== "todo") next.set("view", nextView);
    open.reset();
    setLimit(PAGE_SIZE);
    router.replace(`${pathname}${next.size ? `?${next}` : ""}`, { scroll: false });
  }

  function start(task: EvaluationTask, templateId: string | null) {
    open.mutate({ task, templateId }, { onSuccess: (form) => router.push(`/mentor/evaluations/${form.id}`) });
  }

  async function confirmCancel(reason: string | null) {
    if (!cancelling || cancelBusy.current) return;
    cancelBusy.current = true;
    try {
      await cancel.mutateAsync({ task: cancelling.task, reason });
      setToast({ variant: "success", message: reason === null
        ? `Đã hủy bản nháp của ${cancelling.task.candidateName}. Bạn có thể bắt đầu đánh giá lại.`
        : `Đã hủy đánh giá ${cancelling.task.candidateName}.` });
    } catch (cause) {
      setToast({ variant: "destructive", message: getErrorMessage(cause, "Không hủy được phiếu. Vui lòng thử lại.") });
    }
    cancelBusy.current = false;
    setCancelling(null);
  }

  function action(task: EvaluationTask) {
    if (!isOpenTask(task.status)) return primaryAction(task);
    return (
      <div className="inline-flex items-center justify-end gap-2">
        {primaryAction(task)}
        <TaskCancelMenu task={task} disabled={open.isPending || cancel.isPending}
          onSelect={(kind) => { setToast(null); setCancelling({ task, kind }); }} />
      </div>
    );
  }

  function primaryAction(task: EvaluationTask) {
    const label = STATUS[task.status].action;
    const name = `${label}: ${task.candidateName}, ${task.title}`;
    if (task.evaluationId) {
      return (
        <Link href={`/mentor/evaluations/${task.evaluationId}`} aria-label={name}
          className="inline-flex min-h-11 items-center font-semibold text-[var(--brand)] hover:underline">{label}</Link>
      );
    }
    if (task.status === "CANCELLED") {
      return <Button type="button" variant="outline" aria-label={name} onClick={() => setViewing(task)}>{label}</Button>;
    }
    const opening = open.isPending && taskKey(open.variables.task) === taskKey(task);
    return (
      <Button type="button" aria-label={name} disabled={open.isPending}
        onClick={() => task.templateId ? start(task, null) : setChoosing(task)}>
        {opening ? "Đang mở…" : label}
      </Button>
    );
  }

  return (
    <div className="hr-page">
      <TaskBanner title="Cần đánh giá" eyebrow="Phiếu đánh giá năng lực" illustration="applications" compact
        description="Chấm phiếu năng lực cho thực tập sinh bạn phụ trách." />

      {open.error && !choosing && <p role="alert" className="text-sm text-destructive">{getErrorMessage(open.error)}</p>}

      {error ? (
        <div role="alert" className="hr-surface">
          <p>{getErrorMessage(error)}</p>
          <Button variant="outline" className="mt-3" onClick={() => void refetch()}>Thử lại</Button>
        </div>
      ) : isPending ? (
        <div role="status" aria-label="Đang tải" className="space-y-3">
          {[0, 1, 2].map((row) => <div key={row} className="h-16 rounded-xl bg-[var(--surface-border)] motion-safe:animate-pulse" />)}
        </div>
      ) : all.length === 0 ? (
        <div className="hr-surface py-12 text-center">
          <ClipboardCheck className="mx-auto mb-4 size-9 text-[var(--brand)]" aria-hidden="true" />
          <h2 className="text-lg font-semibold">Bạn chưa phụ trách thực tập sinh nào.</h2>
          <p className="hr-description">Khi bạn được phân công, người cần đánh giá sẽ xuất hiện tại đây.</p>
          <Button variant="outline" className="mt-3" onClick={() => void refetch()}>Kiểm tra phân công</Button>
        </div>
      ) : (
        <>
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div role="group" aria-label="Lọc theo trạng thái" className="flex gap-2 max-sm:w-full max-sm:[&>button]:flex-1 max-sm:[&>button]:px-2">
              <Button type="button" size="lg" variant={view === "todo" ? "default" : "outline"} aria-pressed={view === "todo"}
                onClick={() => navigate(batch, "todo")}>Cần làm ({todo.length})</Button>
              <Button type="button" size="lg" variant={view === "sent" ? "default" : "outline"} aria-pressed={view === "sent"}
                onClick={() => navigate(batch, "sent")}>Đã gửi ({sent.length})</Button>
              <Button type="button" size="lg" variant={view === "cancelled" ? "default" : "outline"} aria-pressed={view === "cancelled"}
                onClick={() => navigate(batch, "cancelled")}>Đã hủy ({cancelled.length})</Button>
            </div>
            <div className="w-full sm:w-72">
              <SelectMenu aria-label="Lọc theo đợt" value={batch} onValueChange={(value) => navigate(value, view)}
                options={[{ value: "", label: "Tất cả các đợt" }, ...Array.from(batches, ([value, label]) => ({ value, label }))]} />
            </div>
          </div>
          {batch && counted > 0 && (
            <div className="w-full space-y-2 sm:w-80">
              <p className="text-sm font-semibold text-[var(--heading)]">Đợt này đã gửi {sent.length}/{counted} phiếu</p>
              <div role="progressbar" aria-label="Tiến độ gửi phiếu của đợt" aria-valuemin={0} aria-valuemax={counted} aria-valuenow={sent.length}
                className="h-2 overflow-hidden rounded-full bg-slate-200">
                <div className="h-full rounded-full bg-[var(--brand)] transition-[width] motion-reduce:transition-none"
                  style={{ width: `${(sent.length / counted) * 100}%` }} />
              </div>
            </div>
          )}
          {view === "todo" && todo.length > 0 && (
            <p role="status" className="text-sm">
              Còn <strong>{todo.length}</strong> phiếu chưa gửi
              {overdue > 0 && <>, <strong className="text-destructive">{overdue} quá hạn</strong></>}
            </p>
          )}
          {items.length === 0 ? (
            <div className="hr-surface py-12 text-center">
              <ClipboardCheck className="mx-auto mb-4 size-9 text-[var(--brand)]" aria-hidden="true" />
              <h2 className="text-lg font-semibold">{EMPTY[view]}</h2>
            </div>
          ) : <>
          <div className="hr-table-container max-md:hidden">
            <div className="relative overflow-x-auto" role="region" aria-label="Danh sách cần đánh giá" tabIndex={0}>
              <table className="hr-table min-w-[680px]">
                <thead><tr>
                  <th scope="col">Họ tên</th><th scope="col">Đợt thực tập</th><th scope="col">{view === "cancelled" ? "Ngày hủy" : "Hạn"}</th>
                  <th scope="col">Trạng thái</th><th scope="col"><span className="sr-only">Thao tác</span></th>
                </tr></thead>
                <tbody>
                  {items.map((task) => (
                    <tr key={taskKey(task)}>
                      <td className="font-semibold text-[var(--heading)]">
                        <div className="flex items-center gap-3"><PersonAvatar name={task.candidateName} />{task.candidateName}</div>
                      </td>
                      <td>{task.title}{task.detail && <span className="block text-xs text-muted-foreground">{task.detail}</span>}<CancelReason task={task} /></td>
                      <td><TaskDate task={task} /></td>
                      <td><TaskBadge task={task} /></td>
                      <td className="text-right">{action(task)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
          <ul className="space-y-3 md:hidden" aria-label="Danh sách cần đánh giá">
            {items.map((task) => (
              <li key={taskKey(task)} className="hr-surface space-y-3">
                <div className="flex items-center gap-3">
                  <PersonAvatar name={task.candidateName} />
                  <h2 className="min-w-0 flex-1 break-words font-semibold">{task.candidateName}</h2>
                  <TaskBadge task={task} />
                </div>
                <p className="break-words text-sm">{task.title}{task.detail && <span className="block text-xs text-muted-foreground">{task.detail}</span>}</p>
                <CancelReason task={task} />
                <div className="flex items-center justify-between gap-3">
                  <div className="text-sm"><TaskDate task={task} /></div>
                  {action(task)}
                </div>
              </li>
            ))}
          </ul>
          {view !== "todo" && closed.length > limit && (
            <Button type="button" variant="outline" size="lg" className="self-center" onClick={() => setLimit(limit + PAGE_SIZE)}>
              Xem thêm phiếu (còn {closed.length - limit})
            </Button>
          )}
          </>}
        </>
      )}

      {choosing && (
        <TemplateDialog task={choosing} pending={open.isPending} error={open.error}
          onClose={() => { if (!open.isPending) { open.reset(); setChoosing(null); } }}
          onStart={(templateId) => start(choosing, templateId)} />
      )}
      {cancelling?.kind === "discard" && (
        <DiscardDraftDialog pending={cancel.isPending} onConfirm={() => void confirmCancel(null)} onClose={() => setCancelling(null)} />
      )}
      {cancelling?.kind === "cancel" && (
        <CancelEvaluationDialog task={cancelling.task} pending={cancel.isPending}
          onConfirm={(reason) => void confirmCancel(reason)} onClose={() => setCancelling(null)} />
      )}
      {viewing && <CancelledTaskDialog task={viewing} onClose={() => setViewing(null)} />}
      {toast && (
        <Alert variant={toast.variant} className="fixed right-4 bottom-4 z-40 w-[calc(100%-2rem)] max-w-sm shadow-lg">{toast.message}</Alert>
      )}
    </div>
  );
}

/** Tab Đã hủy hiện ngày hủy, không hiện hạn hay cảnh báo quá hạn. */
function TaskDate({ task }: { task: EvaluationTask }) {
  return task.cancelledAt ? <span className="whitespace-nowrap"><span className="md:hidden">Hủy ngày </span>{formatDay(task.cancelledAt)}</span>
    : <TaskDue task={task} />;
}

function CancelReason({ task }: { task: EvaluationTask }) {
  return task.cancelReason
    ? <span className="mt-1 line-clamp-2 max-w-md text-xs break-words text-muted-foreground">Lý do: {task.cancelReason}</span> : null;
}

function TaskBadge({ task }: { task: EvaluationTask }) {
  const { label, tone } = STATUS[task.status];
  return <span className="mtr-badge" data-tone={tone}>{label}</span>;
}

/** Đợt chưa có mẫu mặc định: mentor chọn một mẫu đang hoạt động. */
function TemplateDialog({ task, pending, error, onClose, onStart }: {
  task: EvaluationTask;
  pending: boolean;
  error: Error | null;
  onClose(): void;
  onStart(templateId: string): void;
}) {
  const [templateId, setTemplateId] = useState("");
  const templates = useQuery({
    queryKey: ["evaluation-templates", task.context],
    queryFn: ({ signal }) => evaluationService.listTemplates(task.context, signal),
  });
  const problem = error ?? templates.error;
  return (
    <FormDialog title="Chọn mẫu phiếu" onClose={onClose}>
      <div className="space-y-5">
        <p className="text-sm text-muted-foreground">
          {task.title} chưa có mẫu phiếu mặc định. Chọn mẫu phù hợp để đánh giá {task.candidateName}. Không đổi được mẫu sau khi bắt đầu.
        </p>
        {templates.data?.length === 0
          ? <p role="alert" className="text-sm">Chưa có mẫu phiếu nào đang hoạt động. Liên hệ quản trị viên để tạo mẫu.</p>
          : <SelectMenu aria-label="Mẫu phiếu" value={templateId} onValueChange={setTemplateId} disabled={!templates.data || pending}
              placeholder={templates.isPending ? "Đang tải mẫu phiếu…" : "Chọn mẫu phiếu"}
              options={(templates.data ?? []).map((template) => ({ value: template.id, label: template.name }))} />}
        {problem && <p role="alert" className="text-sm text-destructive">{getErrorMessage(problem)}</p>}
        <div className="flex justify-end gap-3">
          <Button type="button" variant="outline" size="lg" disabled={pending} onClick={onClose}>Huỷ</Button>
          <Button type="button" size="lg" disabled={!templateId || pending} onClick={() => onStart(templateId)}>
            {pending ? "Đang mở…" : "Bắt đầu đánh giá"}
          </Button>
        </div>
      </div>
    </FormDialog>
  );
}
