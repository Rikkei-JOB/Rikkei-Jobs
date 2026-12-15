"use client";

import { Suspense, useState } from "react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { ClipboardCheck } from "lucide-react";
import { PersonAvatar, TaskDue } from "@/app/components/evaluations/evaluation-task-parts";
import { isPastDay } from "@/app/components/mentor/mentor-utils";
import { FormDialog } from "@/app/components/profile/form-dialog";
import { Button } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { TaskBanner } from "@/app/components/ui/task-banner";
import type { EvaluationContext, EvaluationTask, EvaluationTaskStatus } from "@/interface/evaluation";
import { getErrorMessage } from "@/services/api";
import { evaluationService, useEvaluationTasks, useOpenEvaluationTask } from "@/services/evaluation.service";
import "@/app/components/mentor/mentor.css";

const TABS: { key: EvaluationContext; param: string; label: string; column: string; empty: string }[] = [
  { key: "INTERNSHIP", param: "internship", label: "Thực tập", column: "Đợt thực tập", empty: "Bạn chưa phụ trách thực tập sinh nào." },
  { key: "INTERVIEW", param: "interview", label: "Phỏng vấn", column: "Vòng phỏng vấn", empty: "Bạn chưa được mời vào vòng phỏng vấn nào." },
];

const STATUS: Record<EvaluationTaskStatus, { label: string; tone: string; action: string }> = {
  TODO: { label: "Chưa làm", tone: "review", action: "Bắt đầu" },
  DRAFT: { label: "Nháp", tone: "pending", action: "Tiếp tục" },
  SUBMITTED: { label: "Đã gửi", tone: "pass", action: "Xem phiếu" },
};

const PAGE_SIZE = 20;

const taskKey = (task: EvaluationTask) => task.interviewRoundId ?? `${task.userId}:${task.batchId}`;

export function EvaluationTaskList() {
  return <Suspense fallback={null}><EvaluationTaskListContent /></Suspense>;
}

function EvaluationTaskListContent() {
  const params = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();
  const internship = useEvaluationTasks("INTERNSHIP");
  const interview = useEvaluationTasks("INTERVIEW");
  const open = useOpenEvaluationTask();
  const [limit, setLimit] = useState(PAGE_SIZE);
  const [choosing, setChoosing] = useState<EvaluationTask | null>(null);

  const tab = TABS.find((item) => item.param === params.get("tab")) ?? TABS[0];
  const queries = { INTERNSHIP: internship, INTERVIEW: interview };
  const { data, error, isPending, refetch } = queries[tab.key];
  const all = data?.items ?? [];
  const batches = new Map(all.flatMap((task) => task.batchId ? [[task.batchId, task.title] as const] : []));
  const requestedBatch = params.get("batch") ?? "";
  const batch = batches.has(requestedBatch) ? requestedBatch : "";
  const inBatch = batch ? all.filter((task) => task.batchId === batch) : all;
  // Việc cần làm: hạn gần nhất (kể cả quá hạn) lên đầu. Đã gửi: hạn mới nhất lên đầu. Chưa có hạn luôn ở cuối.
  const todo = inBatch.filter((task) => task.status !== "SUBMITTED")
    .sort((a, b) => (a.dueAt ?? "9999").localeCompare(b.dueAt ?? "9999"));
  const sent = inBatch.filter((task) => task.status === "SUBMITTED")
    .sort((a, b) => (b.dueAt ?? "").localeCompare(a.dueAt ?? ""));
  const overdue = todo.filter((task) => task.dueAt && isPastDay(task.dueAt)).length;
  const showSent = params.get("view") === "sent";
  const items = showSent ? sent.slice(0, limit) : todo;

  function navigate(tabParam: string, batchId: string, sentView: boolean) {
    const next = new URLSearchParams();
    if (tabParam !== TABS[0].param) next.set("tab", tabParam);
    if (batchId) next.set("batch", batchId);
    if (sentView) next.set("view", "sent");
    open.reset();
    setLimit(PAGE_SIZE);
    router.replace(`${pathname}${next.size ? `?${next}` : ""}`, { scroll: false });
  }

  function start(task: EvaluationTask, templateId: string | null) {
    open.mutate({ task, templateId }, { onSuccess: (form) => router.push(`/mentor/evaluations/${form.id}`) });
  }

  function action(task: EvaluationTask) {
    const label = STATUS[task.status].action;
    const name = `${label}: ${task.candidateName}, ${task.title}`;
    if (task.evaluationId) {
      return (
        <Link href={`/mentor/evaluations/${task.evaluationId}`} aria-label={name}
          className="inline-flex min-h-11 items-center font-semibold text-[var(--brand)] hover:underline">{label}</Link>
      );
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
        description="Chấm phiếu năng lực cho thực tập sinh bạn phụ trách và ứng viên các vòng phỏng vấn bạn được mời." />

      <div className="mtr-tabs" role="tablist" aria-label="Loại đánh giá">
        {TABS.map((item) => (
          <button key={item.key} type="button" role="tab" className="mtr-tab" aria-selected={tab.key === item.key} onClick={() => navigate(item.param, "", false)}>
            {item.label}<span>{queries[item.key].data?.remaining ?? "–"}</span>
          </button>
        ))}
      </div>

      {open.error && !choosing && <p role="alert" className="text-sm text-destructive">{getErrorMessage(open.error)}</p>}

      {error ? (
        <div role="alert" className="hr-surface">
          <p>{getErrorMessage(error)}</p>
          <Button variant="outline" className="mt-3" onClick={() => void refetch()}>Thử lại</Button>
        </div>
      ) : isPending ? (
        <div role="status" aria-label="Đang tải" className="space-y-3">
          {[0, 1, 2].map((row) => <div key={row} className="h-16 rounded-xl bg-muted motion-safe:animate-pulse" />)}
        </div>
      ) : all.length === 0 ? (
        <div className="hr-surface py-12 text-center">
          <ClipboardCheck className="mx-auto mb-4 size-9 text-[var(--brand)]" aria-hidden="true" />
          <h2 className="text-lg font-semibold">{tab.empty}</h2>
          <p className="hr-description">Khi bạn được phân công, người cần đánh giá sẽ xuất hiện tại đây.</p>
        </div>
      ) : (
        <>
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div role="group" aria-label="Lọc theo trạng thái" className="flex gap-2 max-sm:w-full max-sm:[&>button]:flex-1">
              <Button type="button" size="lg" variant={showSent ? "outline" : "default"} aria-pressed={!showSent}
                onClick={() => navigate(tab.param, batch, false)}>Cần làm ({todo.length})</Button>
              <Button type="button" size="lg" variant={showSent ? "default" : "outline"} aria-pressed={showSent}
                onClick={() => navigate(tab.param, batch, true)}>Đã gửi ({sent.length})</Button>
            </div>
            {tab.key === "INTERNSHIP" && (
              <div className="w-full sm:w-72">
                <SelectMenu aria-label="Lọc theo đợt" value={batch} onValueChange={(value) => navigate(tab.param, value, showSent)}
                  options={[{ value: "", label: "Tất cả các đợt" }, ...Array.from(batches, ([value, label]) => ({ value, label }))]} />
              </div>
            )}
          </div>
          {batch && (
            <div className="w-full space-y-2 sm:w-80">
              <p className="text-sm font-semibold text-[var(--heading)]">Đợt này đã gửi {sent.length}/{inBatch.length} phiếu</p>
              <div role="progressbar" aria-label="Tiến độ gửi phiếu của đợt" aria-valuemin={0} aria-valuemax={inBatch.length} aria-valuenow={sent.length}
                className="h-2 overflow-hidden rounded-full bg-slate-200">
                <div className="h-full rounded-full bg-[var(--brand)] transition-[width] motion-reduce:transition-none"
                  style={{ width: `${(sent.length / inBatch.length) * 100}%` }} />
              </div>
            </div>
          )}
          {!showSent && todo.length > 0 && (
            <p role="status" className="text-sm">
              Còn <strong>{todo.length}</strong> phiếu chưa gửi
              {overdue > 0 && <>, <strong className="text-destructive">{overdue} quá hạn</strong></>}
            </p>
          )}
          {items.length === 0 ? (
            <div className="hr-surface py-12 text-center">
              <ClipboardCheck className="mx-auto mb-4 size-9 text-[var(--brand)]" aria-hidden="true" />
              <h2 className="text-lg font-semibold">{showSent ? "Chưa có phiếu nào đã gửi." : "Bạn đã gửi hết phiếu."}</h2>
            </div>
          ) : <>
          <div className="hr-table-container max-md:hidden">
            <div className="relative overflow-x-auto" role="region" aria-label="Danh sách cần đánh giá" tabIndex={0}>
              <table className="hr-table min-w-[680px]">
                <thead><tr>
                  <th scope="col">Họ tên</th><th scope="col">{tab.column}</th><th scope="col">Hạn</th>
                  <th scope="col">Trạng thái</th><th scope="col"><span className="sr-only">Thao tác</span></th>
                </tr></thead>
                <tbody>
                  {items.map((task) => (
                    <tr key={taskKey(task)}>
                      <td className="font-semibold text-[var(--heading)]">
                        <div className="flex items-center gap-3"><PersonAvatar name={task.candidateName} />{task.candidateName}</div>
                      </td>
                      <td>{task.title}{task.detail && <span className="block text-xs text-muted-foreground">{task.detail}</span>}</td>
                      <td><TaskDue task={task} /></td>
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
                <div className="flex items-center justify-between gap-3">
                  <div className="text-sm"><TaskDue task={task} /></div>
                  {action(task)}
                </div>
              </li>
            ))}
          </ul>
          {showSent && sent.length > limit && (
            <Button type="button" variant="outline" size="lg" className="self-center" onClick={() => setLimit(limit + PAGE_SIZE)}>
              Xem thêm phiếu (còn {sent.length - limit})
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
    </div>
  );
}

function TaskBadge({ task }: { task: EvaluationTask }) {
  const { label, tone } = STATUS[task.status];
  return <span className="mtr-badge" data-tone={tone}>{label}</span>;
}

/** Đợt hoặc vòng chưa có mẫu mặc định: mentor chọn một mẫu đang hoạt động. */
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
