"use client";

import { useMemo } from "react";
import Link from "next/link";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowLeft } from "lucide-react";
import { EvaluationForm, EvaluationStatusBadge, type EvaluationFormSource } from "@/app/components/evaluations/evaluation-form";
import { Button } from "@/app/components/ui/button";
import { COURSE_LEVEL } from "@/config/course-level";
import { getErrorMessage } from "@/services/api";
import { evaluationService, useEvaluationCandidate } from "@/services/evaluation.service";

const errorMessage = (error: unknown) => getErrorMessage(error, "Không thể xử lý phiếu đánh giá. Vui lòng thử lại.");

/** Màn nhập phiếu của mentor đã đăng nhập (DG-04): phiếu bên trái, tóm tắt ứng viên bên phải. */
export function MentorEvaluationForm({ evaluationId }: { evaluationId: string }) {
  const client = useQueryClient();
  const candidate = useEvaluationCandidate(evaluationId);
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
    <div className="hr-page">
      <Link href="/mentor/evaluations" className="inline-flex min-h-11 w-fit items-center gap-2 text-sm font-semibold text-[var(--brand)] hover:underline">
        <ArrowLeft className="size-4" aria-hidden="true" />Danh sách cần đánh giá
      </Link>
      <div className="grid items-start gap-6 min-[1200px]:grid-cols-[minmax(0,1fr)_320px]">
        <section className="hr-surface min-w-0 space-y-6" aria-label="Phiếu đánh giá">
          <EvaluationForm source={source} header={(form) => (
            <header className="flex flex-wrap items-start justify-between gap-3 border-b pb-5">
              <div className="min-w-0">
                <p className="text-sm text-muted-foreground">Phiếu đánh giá</p>
                <h1 className="break-words">{candidate.data?.candidateName ?? "Ứng viên"}</h1>
              </div>
              {form && <EvaluationStatusBadge status={form.status} />}
            </header>
          )} />
        </section>
        <CandidateSummary query={candidate} />
      </div>
    </div>
  );
}

function CandidateSummary({ query }: { query: ReturnType<typeof useEvaluationCandidate> }) {
  const { data, error, isPending, refetch } = query;
  return (
    <aside className="hr-surface min-w-0 space-y-5 max-[1199px]:order-first" aria-label="Tóm tắt ứng viên">
      <h2 className="text-lg font-semibold">Tóm tắt ứng viên</h2>
      {isPending ? <p role="status" className="text-sm text-muted-foreground">Đang tải tóm tắt…</p>
        : error ? (
          <div role="alert" className="space-y-3 text-sm">
            <p>{getErrorMessage(error, "Không tải được tóm tắt ứng viên.")}</p>
            <Button type="button" variant="outline" onClick={() => void refetch()}>Thử lại</Button>
          </div>
        ) : (
          <>
            <section className="space-y-2">
              <h3 className="text-sm font-semibold">Kỹ năng đã xác thực</h3>
              {data.skills.length === 0 ? <p className="text-sm text-muted-foreground">Chưa có kỹ năng được xác thực.</p> : (
                <ul className="max-h-64 space-y-2 overflow-y-auto text-sm">
                  {data.skills.map((skill) => (
                    <li key={skill.code} className="flex items-baseline justify-between gap-3">
                      <span className="min-w-0 break-words">{skill.name}</span>
                      <span className="shrink-0 text-xs text-muted-foreground">
                        <strong className="text-sm text-[var(--heading)]">{Math.round(skill.score)}</strong>
                        {skill.level && ` · ${COURSE_LEVEL[skill.level]}`}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </section>
            <section className="space-y-2">
              <h3 className="text-sm font-semibold">Task thực tập đã nghiệm thu{data.internship && ` (${data.internship.taskCount})`}</h3>
              {data.internship && (
                <p className="break-words text-xs text-muted-foreground">
                  {[data.internship.batchName ?? data.internship.batchId, data.internship.topicName].filter(Boolean).join(" · ")}
                </p>
              )}
              {!data.internship?.tasks.length ? <p className="text-sm text-muted-foreground">Chưa có task được nghiệm thu.</p> : (
                <ul className="max-h-64 space-y-2 overflow-y-auto text-sm">
                  {data.internship.tasks.map((task, index) => (
                    <li key={`${index}-${task.title}`} className="flex items-baseline justify-between gap-3">
                      <span className="min-w-0 break-words">{task.title}</span>
                      <span className="shrink-0 text-xs text-muted-foreground">{task.acceptedScore === null ? "Chưa có điểm" : `${task.acceptedScore}/10`}</span>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          </>
        )}
    </aside>
  );
}
