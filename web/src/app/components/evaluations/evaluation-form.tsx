"use client";

import { useEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import { Ban, CheckCircle2, MessageSquarePlus, type LucideIcon } from "lucide-react";
import { cn } from "cn";
import { ConfirmDialog } from "@/app/components/job/confirm-dialog";
import { BADGE, TONE } from "@/app/components/profile/display";
import { LEVEL_CONFIG } from "@/app/components/skills/level-config";
import { Button } from "@/app/components/ui/button";
import { Input } from "@/app/components/ui/input";
import { Slider } from "@/app/components/ui/slider";
import { Textarea } from "@/app/components/ui/textarea";
import { levelOfScore } from "@/config/course-level";
import { useUnsavedWarning } from "@/hooks/use-unsaved-warning";
import type { Evaluation, EvaluationDraft } from "@/interface/evaluation";
import { useSkillNames } from "@/services/evaluation.service";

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

const scoreId = (criterionId: string) => `evaluation-score-${criterionId}`;

const clock = () => new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh", hour: "2-digit", minute: "2-digit",
}).format(new Date());

/** Cho phần đầu trang dừng tự lưu trước khi hủy phiếu và mở lại khi hủy không thành. */
export interface EvaluationFormControl {
  /** Chờ lượt lưu đang chạy; saveFirst thì lưu nốt nội dung vừa nhập, trả false (không dừng) khi lưu lỗi. */
  stop(saveFirst: boolean): Promise<boolean>;
  resume(): void;
}

/** Màn nhập phiếu: thanh trượt 0–100, tự lưu nháp mỗi 30 giây và khi rời ô, xác nhận trước khi gửi. */
export function EvaluationForm({ source, header }: {
  source: EvaluationFormSource;
  header(form: Evaluation | null, control: EvaluationFormControl): ReactNode;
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

  // Ô nhận xét thu gọn cho tới khi có nội dung hoặc mentor bấm mở; đã mở thì giữ mở dù xoá hết chữ.
  const [openComments, setOpenComments] = useState<string[]>([]);
  const skillNames = useSkillNames().data;

  // Chỉ bản nháp sửa được; phiếu đã gửi và đã hủy đều chỉ xem.
  const readOnly = Boolean(form && form.status !== "DRAFT");
  const draft = form && !readOnly ? draftFrom(form, fields, overall) : null;
  const draftKey = draft ? JSON.stringify(draft) : savedDraft;
  const dirty = draftKey !== savedDraft;
  const invalid = form?.criteria.some(({ criterionId }) => scoreInvalid(fields[criterionId]?.score)) ?? false;
  const total = form?.criteria.length ?? 0;
  const scored = form?.criteria.filter(({ criterionId }) => {
    const score = fields[criterionId]?.score;
    return score && !scoreInvalid(score);
  }).length ?? 0;
  const complete = scored === total;

  const [stopped, setStopped] = useState(false);
  useUnsavedWarning(dirty && !stopped);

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
    setOpenComments(Object.keys(nextFields).filter((id) => nextFields[id].comment));
    setSavedDraft(JSON.stringify(draftFrom(next, nextFields, nextOverall)));
  }

  // Lượt lưu đọc bản mới nhất qua ref: bộ đếm 30 giây và lượt lưu đang chờ không giữ dữ liệu cũ.
  const latest = useRef({ draft, draftKey, dirty, invalid });
  const queue = useRef<Promise<boolean>>(Promise.resolve(true));
  const stoppedRef = useRef(false);
  useEffect(() => {
    latest.current = { draft, draftKey, dirty, invalid };
  });

  /** Các lượt lưu chạy lần lượt để bản cũ không ghi đè bản mới. Không đụng vào ô đang nhập. */
  function save(): Promise<boolean> {
    queue.current = queue.current.then(async () => {
      const current = latest.current;
      if (stoppedRef.current) return true;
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

  function setStop(value: boolean) {
    stoppedRef.current = value;
    setStopped(value);
  }

  const control: EvaluationFormControl = {
    async stop(saveFirst) {
      if (saveFirst && !await save()) return false;
      setStop(true);
      await queue.current;
      return true;
    },
    resume: () => setStop(false),
  };

  const autosave = useRef(save);
  useEffect(() => {
    autosave.current = save;
  });
  useEffect(() => {
    const timer = setInterval(() => void autosave.current(), AUTOSAVE_MS);
    return () => clearInterval(timer);
  }, []);

  function requestSubmit() {
    if (!complete) {
      setMissingWarned(!invalid);
      const first = form?.criteria.find(({ criterionId }) => {
        const score = fields[criterionId]?.score;
        return !score || scoreInvalid(score);
      });
      if (first) document.getElementById(scoreId(first.criterionId))?.focus();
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
      {header(form, control)}
      {!form && !error && <p role="status" className="text-sm text-muted-foreground">Đang tải phiếu đánh giá…</p>}
      {form && (
        <form onSubmit={(event) => event.preventDefault()} onBlur={() => void save()}
          className="space-y-6 [&_:is(input,textarea)]:scroll-mt-28 [&_:is(input,textarea)]:scroll-mb-44">
          <section>
            <h2 className="text-lg font-semibold text-[var(--heading)]">Tiêu chí đánh giá</h2>
            <div className="divide-y divide-[var(--surface-border)]">
              {form.criteria.map((criterion) => (
                <CriterionRow
                  key={criterion.criterionId}
                  id={criterion.criterionId}
                  name={skillNames?.[criterion.skillCode] ?? criterion.skillCode}
                  description={criterion.description}
                  score={fields[criterion.criterionId]?.score ?? ""}
                  comment={fields[criterion.criterionId]?.comment ?? ""}
                  commentOpen={openComments.includes(criterion.criterionId)}
                  readOnly={readOnly}
                  disabled={submitting}
                  onScore={(value) => updateField(criterion.criterionId, "score", value)}
                  onComment={(value) => updateField(criterion.criterionId, "comment", value)}
                  onOpenComment={() => setOpenComments((current) => [...current, criterion.criterionId])}
                />
              ))}
            </div>
          </section>
          {readOnly ? (
            <section className="space-y-2 rounded-xl bg-[var(--page-background)] p-4">
              <h2 className="text-lg font-semibold text-[var(--heading)]">Nhận xét chung</h2>
              <p className="whitespace-pre-wrap break-words text-sm">{overall || "Chưa có nhận xét chung."}</p>
            </section>
          ) : (
            <label className="block text-sm font-semibold text-[var(--heading)]">
              Nhận xét chung
              <Textarea className="mt-2 text-base font-normal sm:text-sm" value={overall} disabled={submitting}
                rows={4} onChange={(event) => setOverall(event.target.value)} />
            </label>
          )}
          {!readOnly && (
            <div className="sticky bottom-0 z-10 -mx-4 -mb-4 space-y-3 rounded-b-xl border-t bg-[var(--surface)] p-4 shadow-[0_-8px_24px_rgb(15_23_42/0.06)] sm:-mx-6 sm:-mb-6 sm:px-6">
              {missingWarned && !complete && <p role="alert" className="text-sm font-medium text-destructive">Nhập đủ điểm cho các tiêu chí trước khi gửi phiếu.</p>}
              {error && <p role="alert" className="text-sm font-medium text-destructive">{error}</p>}
              <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-3">
                <div className="min-w-0 space-y-1">
                  <div className="flex items-center gap-3 text-sm">
                    <span className="font-semibold text-[var(--heading)]">Đã chấm {scored}/{total}</span>
                    <span role="progressbar" aria-label="Tiến độ chấm điểm" aria-valuemin={0} aria-valuemax={total} aria-valuenow={scored}
                      className="h-2 w-24 overflow-hidden rounded-full bg-slate-200">
                      <span className="block h-full rounded-full bg-[var(--brand)] transition-[width] motion-reduce:transition-none"
                        style={{ width: `${total ? (scored / total) * 100 : 0}%` }} />
                    </span>
                  </div>
                  <p role="status" className="text-xs text-muted-foreground">{saveStatus}</p>
                </div>
                <div className="flex gap-3 max-sm:w-full max-sm:[&>button]:flex-1">
                  <Button type="button" variant="outline" size="lg" disabled={submitting || saving || !dirty || invalid} onClick={() => void save()}>Lưu nháp</Button>
                  <Button type="button" size="lg" disabled={submitting} onClick={requestSubmit}>Gửi đánh giá</Button>
                </div>
              </div>
            </div>
          )}
        </form>
      )}
      {error && (!form || readOnly) && <p role="alert" className="text-sm text-destructive">{error}</p>}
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

function CriterionRow({ id, name, description, score, comment, commentOpen, readOnly, disabled, onScore, onComment, onOpenComment }: {
  id: string;
  name: string;
  description: string;
  score: string;
  comment: string;
  commentOpen: boolean;
  readOnly: boolean;
  disabled: boolean;
  onScore(value: string): void;
  onComment(value: string): void;
  onOpenComment(): void;
}) {
  const bad = scoreInvalid(score);
  const value = score && !bad ? Number(score) : null;
  const level = value === null ? null : LEVEL_CONFIG[levelOfScore(value)];
  const errorId = `${scoreId(id)}-error`;
  // Mép phần tô trùng tâm nút trượt (nút rộng 20px, tâm chạy từ 10px đến 100% - 10px).
  const fill = { "--fill": value === null ? "0px" : `calc(10px + (100% - 20px) * ${value / 100})` } as CSSProperties;

  return (
    <section aria-labelledby={`${scoreId(id)}-name`} className="space-y-3 py-5">
      <div className="flex items-start justify-between gap-4">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <h3 id={`${scoreId(id)}-name`} className="break-words text-base font-semibold">{name}</h3>
            <span className={cn(BADGE, "border", level ? level.badgeClass : "border-dashed border-slate-300 text-[var(--text-muted)]")}>
              {level?.label ?? "Chưa chấm"}
            </span>
          </div>
          <p className="mt-1 text-sm leading-6 text-muted-foreground">{description}</p>
        </div>
        {readOnly ? (
          <p className="shrink-0 text-2xl font-bold tabular-nums text-[var(--heading)]">
            {value ?? "–"}<span className="text-sm font-medium text-muted-foreground"> / 100</span>
          </p>
        ) : (
          <label className="shrink-0">
            <span className="sr-only">Điểm {name}</span>
            <Input id={scoreId(id)} className="w-20 [appearance:textfield] text-center text-xl! font-bold tabular-nums text-[var(--heading)] [&::-webkit-inner-spin-button]:appearance-none" type="number"
              min={0} max={100} step={1} inputMode="numeric" placeholder="–" value={score} disabled={disabled}
              aria-invalid={bad || undefined} aria-describedby={bad ? errorId : undefined}
              onChange={(event) => onScore(event.target.value)} />
          </label>
        )}
      </div>
      {!readOnly && (
        <div style={fill} className="py-2">
          <Slider
            className={cn("block bg-slate-200 bg-[linear-gradient(to_right,var(--brand)_var(--fill),transparent_var(--fill))] opacity-100 [&::-moz-range-track]:bg-transparent",
              value === null && "[&::-moz-range-thumb]:bg-slate-400 [&::-webkit-slider-thumb]:bg-slate-400")}
            aria-label={`Thanh trượt ${name}`}
            value={value}
            disabled={disabled}
            onValueChange={(next) => onScore(String(next))}
          />
        </div>
      )}
      {bad && <p id={errorId} role="alert" className="text-xs font-medium text-destructive">Điểm là số nguyên từ 0 đến 100.</p>}
      {readOnly ? (
        comment && <p className="whitespace-pre-wrap break-words rounded-lg bg-[var(--page-background)] px-4 py-3 text-sm">{comment}</p>
      ) : commentOpen ? (
        <label className="block text-sm font-medium">
          <span>Nhận xét {name}</span>
          <Textarea autoFocus={!comment} className="mt-2 text-base font-normal sm:text-sm" value={comment} disabled={disabled}
            onChange={(event) => onComment(event.target.value)} />
        </label>
      ) : (
        <Button type="button" variant="ghost" className="-ml-3 min-h-11 px-3 text-[var(--brand)]" disabled={disabled}
          aria-label={`Thêm nhận xét ${name}`} onClick={onOpenComment}>
          <MessageSquarePlus aria-hidden="true" />Thêm nhận xét
        </Button>
      )}
    </section>
  );
}

const STATUS_BADGE: Record<Evaluation["status"], { label: string; tone: string; icon?: LucideIcon }> = {
  DRAFT: { label: "Bản nháp", tone: TONE.warning },
  SUBMITTED: { label: "Đã gửi · Chỉ xem", tone: TONE.success, icon: CheckCircle2 },
  CANCELLED: { label: "Đã hủy · Chỉ xem", tone: TONE.neutral, icon: Ban },
};

export function EvaluationStatusBadge({ status }: { status: Evaluation["status"] }) {
  const { label, tone, icon: Icon } = STATUS_BADGE[status];
  return (
    <span className={cn(BADGE, "shrink-0 px-3 py-1 font-semibold", tone)}>
      {Icon && <Icon className="size-3.5" aria-hidden="true" />}
      {label}
    </span>
  );
}
