"use client";

import { useMemo, useState, type ReactNode } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, CalendarClock, ChevronDown, GraduationCap } from "lucide-react";
import { cn } from "cn";
import { EvaluationForm, EvaluationStatusBadge, type EvaluationFormSource } from "@/app/components/evaluations/evaluation-form";
import { EvaluationCancel, EvaluationToast } from "@/app/components/evaluations/evaluation-task-cancel";
import { formatDay, isOpenTask, PersonAvatar, TaskDue } from "@/app/components/evaluations/evaluation-task-parts";
import { LEVEL_CONFIG } from "@/app/components/skills/level-config";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { levelOfScore } from "@/config/course-level";
import { getErrorMessage } from "@/services/api";
import { evaluationService, useEvaluationCandidate, useEvaluationTasks } from "@/services/evaluation.service";

const errorMessage = (error: unknown) => getErrorMessage(error, "Không thể xử lý phiếu đánh giá. Vui lòng thử lại.");

/** Màn nhập phiếu của mentor đã đăng nhập (DG-04): phiếu bên trái, tóm tắt ứng viên bên phải. */
export function MentorEvaluationForm({ evaluationId }: { evaluationId: string }) {
  const client = useQueryClient();
  const router = useRouter();
  const candidate = useEvaluationCandidate(evaluationId);
  const internships = useEvaluationTasks("INTERNSHIP");
  const task = internships.data?.items
    ?.find((item) => item.evaluationId === evaluationId);
  const name = candidate.data?.candidateName ?? task?.candidateName;
  const source = useMemo<EvaluationFormSource>(() => ({
    load: (signal) => evaluationService.get(evaluationId, signal),
    save: (draft) => evaluationService.save(evaluationId, draft),
    async submit() {
      const form = await evaluationService.submit(evaluationId);
      void client.invalidateQueries({ queryKey: ["mentor", "evaluation-tasks"] });
      return form;
    },
    errorMessage,
  }), [evaluationId, client]);

  return (
    <div className="hr-page gap-4!">
      <Link href="/mentor/evaluations" className="inline-flex min-h-11 w-fit items-center gap-2 text-sm font-semibold text-[var(--brand)] hover:underline">
        <ArrowLeft className="size-4" aria-hidden="true" />Danh sách cần đánh giá
      </Link>
      <div className="grid items-start gap-6 min-[1200px]:grid-cols-[minmax(0,1fr)_320px]">
        <section className="hr-surface min-w-0 space-y-6 sm:p-6!" aria-label="Phiếu đánh giá">
          <EvaluationForm source={source} header={(form, control) => (
            <header className="flex flex-wrap items-start justify-between gap-4 border-b pb-5">
              <div className="flex min-w-0 items-center gap-4">
                <PersonAvatar name={name ?? ""} large />
                <div className="min-w-0">
                  <h1 className="break-words text-2xl! leading-8!">{name ?? "Ứng viên"}</h1>
                  {task && (
                    <div className="mt-1 flex flex-wrap gap-x-4 gap-y-1 text-sm text-muted-foreground">
                      <span className="inline-flex items-center gap-1.5"><GraduationCap className="size-4 shrink-0" aria-hidden="true" />{task.title}</span>
                      <span className="inline-flex items-center gap-1.5"><CalendarClock className="size-4 shrink-0" aria-hidden="true" /><TaskDue task={task} /></span>
                    </div>
                  )}
                </div>
              </div>
              {form && (
                <div className="flex items-center gap-2">
                  <EvaluationStatusBadge status={form.status} />
                  {form.status === "DRAFT" && task && isOpenTask(task.status) && (
                    <EvaluationCancel task={task} onBefore={(kind) => control.stop(kind === "cancel")}
                      onFailed={control.resume} onDone={() => router.push("/mentor/evaluations")} />
                  )}
                </div>
              )}
              {form?.status === "CANCELLED" && task?.cancelledAt && (
                <Alert className="border-slate-200 bg-slate-50 text-[#334155]">
                  <p className="font-semibold">Đã hủy ngày {formatDay(task.cancelledAt)}</p>
                  <p className="mt-1 whitespace-pre-wrap break-words">Lý do: {task.cancelReason}</p>
                </Alert>
              )}
            </header>
          )} />
        </section>
        <CandidateSummary query={candidate} />
      </div>
      <EvaluationToast />
    </div>
  );
}

function CandidateSummary({ query }: { query: ReturnType<typeof useEvaluationCandidate> }) {
  const { data, error, isPending, refetch } = query;
  // Dưới 1200px phần này nằm trên phiếu nên mặc định thu gọn, tránh đẩy phiếu xuống sâu.
  const [open, setOpen] = useState(false);
  return (
    <aside aria-label="Tóm tắt ứng viên"
      className="hr-surface min-w-0 max-[1199px]:order-first max-[1199px]:py-2! min-[1200px]:sticky min-[1200px]:top-[var(--app-sticky-offset,88px)] min-[1200px]:max-h-[calc(100dvh-104px)] min-[1200px]:overflow-y-auto">
      <h2 className="text-lg font-semibold">
        <span className="max-[1199px]:hidden">Tóm tắt ứng viên</span>
        <button type="button" aria-expanded={open} onClick={() => setOpen(!open)}
          className="flex min-h-11 w-full cursor-pointer items-center justify-between gap-3 text-left text-base! min-[1200px]:hidden">
          Tóm tắt ứng viên<ChevronDown className={cn("size-5 transition-transform motion-reduce:transition-none", open && "rotate-180")} aria-hidden="true" />
        </button>
      </h2>
      <div className={cn("space-y-6 pt-4", !open && "max-[1199px]:hidden")}>
        {isPending ? <p role="status" className="text-sm text-muted-foreground">Đang tải tóm tắt…</p>
          : error ? (
            <div role="alert" className="space-y-3 text-sm">
              <p>{getErrorMessage(error, "Không tải được tóm tắt ứng viên.")}</p>
              <Button type="button" variant="outline" onClick={() => void refetch()}>Thử lại</Button>
            </div>
          ) : (
            <>
              <SummarySection title="Kỹ năng đã xác thực">
                {data.skills.length === 0 ? <p className="text-sm text-muted-foreground">Chưa có kỹ năng được xác thực.</p> : (
                  <ul className="space-y-3 text-sm">
                    {data.skills.map((skill) => {
                      const level = LEVEL_CONFIG[skill.level ?? levelOfScore(skill.score)];
                      return (
                        <li key={skill.code}>
                          <div className="flex items-baseline justify-between gap-3">
                            <span className="min-w-0 break-words">{skill.name}</span>
                            <span className="shrink-0 text-xs text-muted-foreground">
                              {level.label} · <strong className="text-sm tabular-nums text-[var(--heading)]">{Math.round(skill.score)}</strong>
                            </span>
                          </div>
                          <div aria-hidden="true" className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-slate-100">
                            <div className={cn("h-full rounded-full", level.barClass)} style={{ width: `${skill.score}%` }} />
                          </div>
                        </li>
                      );
                    })}
                  </ul>
                )}
              </SummarySection>
              <SummarySection title={`Task thực tập đã nghiệm thu${data.internship ? ` (${data.internship.taskCount})` : ""}`}>
                {data.internship && (
                  <p className="break-words text-xs text-muted-foreground">
                    {[data.internship.batchName ?? data.internship.batchId, data.internship.topicName].filter(Boolean).join(" · ")}
                  </p>
                )}
                {!data.internship?.tasks.length ? <p className="text-sm text-muted-foreground">Chưa có task được nghiệm thu.</p> : (
                  <ul className="divide-y divide-[var(--surface-border)] text-sm">
                    {data.internship.tasks.map((item, index) => (
                      <li key={`${index}-${item.title}`} className="flex items-baseline justify-between gap-3 py-2">
                        <span className="min-w-0 break-words">{item.title}</span>
                        <span className="shrink-0 text-xs text-muted-foreground">
                          {item.acceptedScore === null ? "Chưa có điểm"
                            : <><strong className="text-sm tabular-nums text-[var(--heading)]">{item.acceptedScore}</strong>/10</>}
                        </span>
                      </li>
                    ))}
                  </ul>
                )}
              </SummarySection>
            </>
          )}
      </div>
    </aside>
  );
}

function SummarySection({ title, children }: { title: string; children: ReactNode }) {
  return <section className="space-y-3"><h3 className="text-sm font-semibold">{title}</h3>{children}</section>;
}
