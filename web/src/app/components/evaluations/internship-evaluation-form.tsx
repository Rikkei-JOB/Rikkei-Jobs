"use client";

import { useMemo, useState } from "react";
import { EvaluationForm, EvaluationStatusBadge, type EvaluationFormSource } from "@/app/components/evaluations/evaluation-form";
import { ApiError, getErrorMessage } from "@/services/api";
import { evaluationLinkService, type EvaluationSession } from "@/services/evaluation-link.service";

function errorMessage(error: unknown) {
  if (error instanceof ApiError && error.status === 401) {
    return "Phiên đánh giá đã hết hạn hoặc link đã được thay thế. Vui lòng mở lại liên kết từ lms-pm.";
  }
  return getErrorMessage(error, "Không thể tải phiếu. Vui lòng mở lại liên kết từ lms-pm.");
}

/** Phiếu mở từ link lms-pm (TT-04): dùng phiên giới hạn một phiếu, không cần đăng nhập. */
export function InternshipEvaluationForm({ evaluationId }: { evaluationId: string }) {
  const [session, setSession] = useState<EvaluationSession | null>(null);
  const source = useMemo<EvaluationFormSource>(() => ({
    async load(signal) {
      const current = evaluationLinkService.session(evaluationId);
      const form = await evaluationLinkService.get(current, signal);
      if (!signal.aborted) setSession(current);
      return form;
    },
    // async để lỗi hết phiên trong session() thành promise bị từ chối.
    save: async (draft) => evaluationLinkService.save(evaluationLinkService.session(evaluationId), draft),
    submit: async () => evaluationLinkService.submit(evaluationLinkService.session(evaluationId)),
    errorMessage,
  }), [evaluationId]);

  return (
    <main className="candidate-brand min-h-screen bg-[var(--page-background)] px-4 py-8 sm:py-12">
      <article className="mx-auto max-w-3xl space-y-6 rounded-xl border bg-card p-4 sm:p-6">
        <EvaluationForm source={source} header={(form) => (
          <header className="space-y-3 border-b pb-5">
            <h1 className="text-2xl font-semibold text-[var(--heading)] sm:text-3xl">Phiếu đánh giá thực tập</h1>
            {form && session && (
              <div className="flex flex-wrap items-start justify-between gap-3">
                <dl className="space-y-2 text-sm">
                  <div><dt className="text-muted-foreground">Thực tập sinh</dt><dd className="font-semibold">{session.candidateName}</dd></div>
                  <div><dt className="text-muted-foreground">Đợt thực tập</dt><dd>{session.batchCode}</dd></div>
                </dl>
                <EvaluationStatusBadge status={form.status} />
              </div>
            )}
          </header>
        )} />
      </article>
    </main>
  );
}
