"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";
import { ConfirmDialog } from "@/app/components/job/confirm-dialog";
import { Button } from "@/app/components/ui/button";
import { Input } from "@/app/components/ui/input";
import { Slider } from "@/app/components/ui/slider";
import { Textarea } from "@/app/components/ui/textarea";
import { useUnsavedWarning } from "@/hooks/use-unsaved-warning";
import type { Evaluation, EvaluationDraft } from "@/interface/evaluation";

const AUTOSAVE_MS = 30_000;

type Fields = Record<string, { score: string; comment: string }>;

/** Nguồn phiếu: phiên đăng nhập của mentor (DG-04) hoặc phiên từ link lms-pm (TT-04). Giữ tham chiếu ổn định. */
export interface EvaluationFormSource {
  load(signal: AbortSignal): Promise<Evaluation>;
  save(draft: EvaluationDraft): Promise<Evaluation>;
  submit(): Promise<Evaluation>;
  errorMessage(error: unknown): string;
}

function fieldsFrom(form: Evaluation): Fields {
  return Object.fromEntries(form.scores.map((score) =>
    [score.criterionId, { score: score.score === null ? "" : String(score.score), comment: score.comment ?? "" }]));
}

const scoreInvalid = (score: string | undefined) => Boolean(score) && !(/^\d{1,3}$/.test(score!) && Number(score) <= 100);

function draftFrom(form: Evaluation, fields: Fields, overall: string): EvaluationDraft {
  return {
    scores: form.criteria.flatMap(({ criterionId }) => {
      const field = fields[criterionId];
      const comment = field?.comment.trim() || null;
      if (!field || (!field.score && !comment)) return [];
      return [{ criterionId, score: field.score ? Number(field.score) : null, comment }];
    }),
    overallComment: overall.trim() || null,
  };
}

const clock = () => new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh", hour: "2-digit", minute: "2-digit",
}).format(new Date());

/** Màn nhập phiếu: thanh trượt 0–100, tự lưu nháp mỗi 30 giây và khi rời ô, xác nhận trước khi gửi. */
export function EvaluationForm({ source, header }: {
  source: EvaluationFormSource;
  header(form: Evaluation | null): ReactNode;
}) {
  const [form, setForm] = useState<Evaluation | null>(null);
  const [fields, setFields] = useState<Fields>({});
  const [overall, setOverall] = useState("");
  const [savedDraft, setSavedDraft] = useState("");
  const [savedAt, setSavedAt] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // Tách khỏi `error`: lượt tự lưu thành công không được xoá lời nhắc còn thiếu điểm.
  const [missingWarned, setMissingWarned] = useState(false);

  const submitted = form?.status === "SUBMITTED";
  const draft = form && !submitted ? draftFrom(form, fields, overall) : null;
  const draftKey = draft ? JSON.stringify(draft) : savedDraft;
  const dirty = draftKey !== savedDraft;
  const invalid = form?.criteria.some(({ criterionId }) => scoreInvalid(fields[criterionId]?.score)) ?? false;
  const complete = form?.criteria.every(({ criterionId }) => fields[criterionId]?.score) ?? false;

  useUnsavedWarning(dirty);

  useEffect(() => {
    const controller = new AbortController();
    source.load(controller.signal).then((loaded) => {
      if (controller.signal.aborted) return;
      show(loaded);
    }).catch((cause: unknown) => {
      if (!controller.signal.aborted) setError(source.errorMessage(cause));
    });
    return () => controller.abort();
  }, [source]);

  function show(next: Evaluation) {
    const nextFields = fieldsFrom(next);
    const nextOverall = next.overallComment ?? "";
    setForm(next);
    setFields(nextFields);
    setOverall(nextOverall);
    setSavedDraft(JSON.stringify(draftFrom(next, nextFields, nextOverall)));
  }

  // Lượt lưu đọc bản mới nhất qua ref: bộ đếm 30 giây và lượt lưu đang chờ không giữ dữ liệu cũ.
  const latest = useRef({ draft, draftKey, dirty, invalid });
  const queue = useRef<Promise<boolean>>(Promise.resolve(true));
  useEffect(() => {
    latest.current = { draft, draftKey, dirty, invalid };
  });

  /** Các lượt lưu chạy lần lượt để bản cũ không ghi đè bản mới. Không đụng vào ô đang nhập. */
  function save(): Promise<boolean> {
    queue.current = queue.current.then(async () => {
      const current = latest.current;
      if (!current.dirty || !current.draft) return true;
      if (current.invalid) return false;
      setSaving(true);
      try {
        await source.save(current.draft);
        latest.current = { ...latest.current, dirty: latest.current.draftKey !== current.draftKey };
        setSavedDraft(current.draftKey);
        setSavedAt(clock());
        setError(null);
        return true;
      } catch (cause) {
        setError(source.errorMessage(cause));
        return false;
      } finally {
        setSaving(false);
      }
    });
    return queue.current;
  }

  const autosave = useRef(save);
  useEffect(() => {
    autosave.current = save;
  });
  useEffect(() => {
    const timer = setInterval(() => void autosave.current(), AUTOSAVE_MS);
    return () => clearInterval(timer);
  }, []);

  function requestSubmit() {
    if (invalid) return;
    if (!complete) {
      setMissingWarned(true);
      return;
    }
    setError(null);
    setConfirming(true);
  }

  async function submit() {
    setSubmitting(true);
    try {
      if (await save()) show(await source.submit());
    } catch (cause) {
      setError(source.errorMessage(cause));
    } finally {
      setSubmitting(false);
      setConfirming(false);
    }
  }

  function updateField(criterionId: string, key: "score" | "comment", value: string) {
    setFields((current) => ({
      ...current,
      [criterionId]: { ...(current[criterionId] ?? { score: "", comment: "" }), [key]: value },
    }));
  }

  const saveStatus = saving ? "Đang lưu…"
    : dirty ? "Có thay đổi chưa lưu"
    : savedAt ? `Đã lưu lúc ${savedAt}`
    : "Phiếu tự lưu mỗi 30 giây và khi rời ô nhập.";

  return (
    <>
      {header(form)}
      {!form && !error && <p role="status" className="text-sm text-muted-foreground">Đang tải phiếu đánh giá…</p>}
      {form && (
        <form onSubmit={(event) => event.preventDefault()} onBlur={() => void save()} className="space-y-6">
          <section className="space-y-3">
            <h2 className="text-lg font-semibold text-[var(--heading)]">Tiêu chí đánh giá</h2>
            {form.criteria.map((criterion) => {
              const field = fields[criterion.criterionId];
              const bad = scoreInvalid(field?.score);
              const errorId = `score-error-${criterion.criterionId}`;
              return (
                <section key={criterion.criterionId} className="space-y-3 rounded-xl border bg-card p-4">
                  <h3 className="font-semibold">{criterion.skillCode}</h3>
                  <p className="text-sm leading-6 text-muted-foreground">{criterion.description}</p>
                  {submitted ? (
                    <div className="space-y-1 text-sm">
                      <p className="font-semibold">{field?.score ? `${field.score} / 100` : "Chưa có điểm"}</p>
                      {field?.comment && <p className="whitespace-pre-wrap break-words">{field.comment}</p>}
                    </div>
                  ) : (
                    <>
                      <div className="flex items-center gap-4">
                        <Slider
                          className="bg-slate-300"
                          aria-label={`Thanh trượt ${criterion.skillCode}`}
                          value={field?.score && !bad ? Number(field.score) : null}
                          disabled={submitting}
                          onValueChange={(value) => updateField(criterion.criterionId, "score", String(value))}
                        />
                        <label className="flex shrink-0 items-center gap-2 text-sm font-medium">
                          <span className="sr-only">Điểm {criterion.skillCode}</span>
                          <Input className="w-20 text-center text-base tabular-nums sm:text-sm" type="number" min={0} max={100} step={1}
                            inputMode="numeric" value={field?.score ?? ""} disabled={submitting}
                            aria-invalid={bad || undefined} aria-describedby={bad ? errorId : undefined}
                            onChange={(event) => updateField(criterion.criterionId, "score", event.target.value)} />
                          <span aria-hidden="true" className="text-muted-foreground">/ 100</span>
                        </label>
                      </div>
                      {bad && <p id={errorId} role="alert" className="text-xs font-medium text-destructive">Điểm là số nguyên từ 0 đến 100.</p>}
                      <label className="block text-sm font-medium">
                        Nhận xét {criterion.skillCode}
                        <Textarea className="mt-2 text-base sm:text-sm" value={field?.comment ?? ""} disabled={submitting}
                          onChange={(event) => updateField(criterion.criterionId, "comment", event.target.value)} />
                      </label>
                    </>
                  )}
                </section>
              );
            })}
          </section>
          {submitted ? (
            <section className="space-y-3">
              <h2 className="text-lg font-semibold text-[var(--heading)]">Nhận xét chung</h2>
              <p className="whitespace-pre-wrap break-words text-sm">{overall || "Chưa có nhận xét chung."}</p>
            </section>
          ) : (
            <label className="block text-sm font-medium">
              Nhận xét chung
              <Textarea className="mt-2 text-base sm:text-sm" value={overall} disabled={submitting}
                rows={4} onChange={(event) => setOverall(event.target.value)} />
            </label>
          )}
          {!submitted && (
            <div className="flex flex-wrap items-center gap-3">
              <Button type="button" variant="outline" size="lg" disabled={submitting || saving || !dirty || invalid} onClick={() => void save()}>Lưu nháp</Button>
              <Button type="button" size="lg" disabled={submitting} onClick={requestSubmit}>Gửi đánh giá</Button>
              <p role="status" className="text-sm text-muted-foreground">{saveStatus}</p>
            </div>
          )}
        </form>
      )}
      {missingWarned && !complete && <p role="alert" className="text-sm text-destructive">Nhập đủ điểm cho các tiêu chí trước khi gửi phiếu.</p>}
      {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
      {confirming && (
        <ConfirmDialog
          title="Gửi phiếu đánh giá?"
          description="Gửi xong không sửa được. Kiểm tra lại điểm và nhận xét trước khi gửi."
          confirmLabel="Gửi phiếu"
          pending={submitting}
          onConfirm={() => void submit()}
          onCancel={() => setConfirming(false)}
        />
      )}
    </>
  );
}

export function EvaluationStatusBadge({ status }: { status: Evaluation["status"] }) {
  return (
    <span className={status === "SUBMITTED"
      ? "rounded-full bg-emerald-50 px-3 py-1 text-xs font-semibold text-emerald-800"
      : "rounded-full bg-amber-50 px-3 py-1 text-xs font-semibold text-amber-900"}>
      {status === "SUBMITTED" ? "Đã gửi · Chỉ xem" : "Bản nháp"}
    </span>
  );
}
