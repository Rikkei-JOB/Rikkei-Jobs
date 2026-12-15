"use client";

import { useEffect, useState, type FormEvent } from "react";
import { Button } from "@/app/components/ui/button";
import { Input } from "@/app/components/ui/input";
import { Textarea } from "@/app/components/ui/textarea";
import { ApiError, getErrorMessage } from "@/services/api";
import { evaluationLinkService, type InternshipEvaluation } from "@/services/evaluation-link.service";

type Fields = Record<string, { score: string; comment: string }>;
type FormState = {
  form: InternshipEvaluation;
  candidateName: string;
  batchCode: string;
};

function fieldsFrom(form: InternshipEvaluation): Fields {
  return Object.fromEntries(form.scores.map((score) =>
    [score.criterionId, { score: String(score.score), comment: score.comment ?? "" }]));
}

function loadError(error: unknown) {
  if (error instanceof ApiError && error.status === 401) {
    return "Phiên đánh giá đã hết hạn hoặc link đã được thay thế. Vui lòng mở lại liên kết từ lms-pm.";
  }
  return getErrorMessage(error, "Không thể tải phiếu. Vui lòng mở lại liên kết từ lms-pm.");
}

export function InternshipEvaluationForm({ evaluationId }: { evaluationId: string }) {
  const [data, setData] = useState<FormState | null>(null);
  const [fields, setFields] = useState<Fields>({});
  const [overall, setOverall] = useState("");
  const [feedback, setFeedback] = useState<{ text: string; error: boolean } | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    async function load() {
      const session = evaluationLinkService.session(evaluationId);
      const form = await evaluationLinkService.get(session, controller.signal);
      if (controller.signal.aborted) return;
      setFields(fieldsFrom(form));
      setOverall(form.overallComment ?? "");
      setData({ form, candidateName: session.candidateName, batchCode: session.batchCode });
    }
    load().catch((error: unknown) => {
      if (!controller.signal.aborted) setFeedback({ text: loadError(error), error: true });
    });
    return () => controller.abort();
  }, [evaluationId]);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!data || busy || data.form.status !== "DRAFT") return;
    const submitter = (event.nativeEvent as SubmitEvent).submitter;
    const send = submitter instanceof HTMLButtonElement && submitter.value === "submit";
    const scores = data.form.criteria.flatMap(({ criterionId }) => {
      const field = fields[criterionId];
      if (!field?.score) return [];
      return [{ criterionId, score: Number(field.score), comment: field.comment.trim() || null }];
    });
    if (send && scores.length !== data.form.criteria.length) {
      setFeedback({ text: "Nhập đủ điểm cho các tiêu chí trước khi gửi phiếu.", error: true });
      return;
    }
    setBusy(true);
    setFeedback(null);
    try {
      const session = evaluationLinkService.session(evaluationId);
      const draft = await evaluationLinkService.save(session, { scores, overallComment: overall.trim() || null });
      const form = send ? await evaluationLinkService.submit(session) : draft;
      setData({ ...data, form });
      setFields(fieldsFrom(form));
      setFeedback({ text: send ? "Đã gửi phiếu đánh giá." : "Đã lưu nháp.", error: false });
    } catch (error) {
      setFeedback({ text: loadError(error), error: true });
    } finally {
      setBusy(false);
    }
  }

  function updateField(criterionId: string, key: "score" | "comment", value: string) {
    setFields((current) => ({
      ...current,
      [criterionId]: { ...(current[criterionId] ?? { score: "", comment: "" }), [key]: value },
    }));
  }

  const submitted = data?.form.status === "SUBMITTED";
  return (
    <main className="min-h-screen bg-[var(--page-background)] px-4 py-8 sm:py-12">
      <article className="mx-auto max-w-3xl space-y-6 rounded-xl border bg-card p-4 sm:p-6 lg:p-8">
        <header className="space-y-3 border-b pb-5">
          <h1 className="text-2xl font-semibold text-[var(--heading)] sm:text-3xl">Phiếu đánh giá thực tập</h1>
          {data && (
            <div className="flex flex-wrap items-start justify-between gap-3">
              <dl className="space-y-2 text-sm">
                <div><dt className="text-muted-foreground">Thực tập sinh</dt><dd className="font-semibold">{data.candidateName}</dd></div>
                <div><dt className="text-muted-foreground">Đợt thực tập</dt><dd>{data.batchCode}</dd></div>
              </dl>
              <span className={submitted
                ? "rounded-full bg-emerald-50 px-3 py-1 text-xs font-semibold text-emerald-800"
                : "rounded-full bg-amber-50 px-3 py-1 text-xs font-semibold text-amber-900"}>
                {submitted ? "Đã gửi · Chỉ xem" : "Bản nháp"}
              </span>
            </div>
          )}
        </header>
        {!data && !feedback && <p role="status" className="text-sm text-muted-foreground">Đang tải phiếu đánh giá…</p>}
        {data && (
          <form onSubmit={save} className="space-y-6">
            <section className="space-y-3">
              <h2 className="text-lg font-semibold text-[var(--heading)]">Tiêu chí đánh giá</h2>
              {data.form.criteria.map((criterion) => {
                const field = fields[criterion.criterionId];
                return (
                  <section key={criterion.criterionId} className="space-y-3 rounded-xl border p-4">
                    <h3 className="font-semibold">{criterion.skillCode}</h3>
                    <p className="text-sm leading-6 text-muted-foreground">{criterion.description}</p>
                    {submitted ? (
                      <div className="space-y-1 text-sm">
                        <p className="font-semibold">{field ? `${field.score} / 100` : "Chưa có điểm"}</p>
                        {field?.comment && <p className="whitespace-pre-wrap">{field.comment}</p>}
                      </div>
                    ) : (
                      <div className="grid gap-4 sm:grid-cols-[8rem_minmax(0,1fr)]">
                        <label className="space-y-2 text-sm font-medium">
                          <span>Điểm {criterion.skillCode}</span>
                          <Input className="mt-2 text-base sm:text-sm" type="number" min={0} max={100} step={1}
                            inputMode="numeric" value={field?.score ?? ""} disabled={busy}
                            onChange={(e) => updateField(criterion.criterionId, "score", e.target.value)} />
                        </label>
                        <label className="space-y-2 text-sm font-medium">
                          <span>Nhận xét {criterion.skillCode}</span>
                          <Textarea className="mt-2 text-base sm:text-sm" value={field?.comment ?? ""} disabled={busy}
                            onChange={(e) => updateField(criterion.criterionId, "comment", e.target.value)} />
                        </label>
                      </div>
                    )}
                  </section>
                );
              })}
            </section>
            <section className="space-y-3">
              {submitted ? (
                <>
                  <h2 className="text-lg font-semibold text-[var(--heading)]">Nhận xét chung</h2>
                  <p className="whitespace-pre-wrap text-sm">{overall || "Chưa có nhận xét chung."}</p>
                </>
              ) : (
                <label className="block text-sm font-medium">
                  Nhận xét chung
                  <Textarea className="mt-2 text-base sm:text-sm" value={overall} disabled={busy}
                    rows={4} onChange={(e) => setOverall(e.target.value)} />
                </label>
              )}
            </section>
            {!submitted && (
              <div className="flex flex-wrap gap-3">
                <Button type="submit" value="save" variant="outline" disabled={busy}>Lưu nháp</Button>
                <Button type="submit" value="submit" disabled={busy}>Gửi đánh giá</Button>
              </div>
            )}
          </form>
        )}
        {feedback && (
          <p role={feedback.error ? "alert" : "status"} className={feedback.error ? "text-sm text-destructive" : "text-sm text-emerald-800"}>
            {feedback.text}
          </p>
        )}
      </article>
    </main>
  );
}
