"use client";

import { useId, useState } from "react";
import Link from "next/link";
import { AlertCircle, Building2, CheckCircle2, CircleDashed, Clock, Save, XCircle } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { RichTextEditor } from "@/app/components/rich-text/rich-text-editor";
import { isRichEmpty, normalizeRich, plainTextLength, toEditorHtml } from "@/lib/rich-text";
import { useSaveMentorRound } from "@/hooks/use-mentor-rounds";
import type { MentorRoundItem, RoundResult } from "@/interface/hr-application";
import { getErrorMessage } from "@/services/api";
import { useJourneyNow } from "@/app/components/applications/use-journey-now";
import { interviewResultBlockedReason } from "@/app/components/interviews/interview-result-eligibility";
import { RESULT_INFO, dateParts, dayKey, formatTime, relativeDay, stageOf, type RoundStage } from "./mentor-utils";
import "./mentor.css";

export function DateBlock({ value }: { value: string | null }) {
  if (!value) return <span className="mtr-date" data-empty aria-hidden="true"><small>Lịch</small><strong>?</strong></span>;
  const { day, month, weekday } = dateParts(value);
  const today = dayKey(value) === dayKey(new Date());
  return <span className="mtr-date" data-today={today || undefined} aria-hidden="true"><small>{weekday}</small><strong>{day}</strong><small>Th {Number(month)}</small></span>;
}

export function ResultBadge({ result }: { result: RoundResult }) {
  const info = RESULT_INFO[result];
  const Icon = result === "PASS" ? CheckCircle2 : result === "FAIL" ? XCircle : Clock;
  return <span className="mtr-badge" data-tone={info.tone}><Icon aria-hidden="true" />{info.label}</span>;
}

const STAGE_BADGE: Record<RoundStage, { label: string; tone: string } | null> = {
  review: { label: "Cần đánh giá", tone: "review" },
  upcoming: { label: "Sắp diễn ra", tone: "upcoming" },
  unscheduled: { label: "Chưa hẹn lịch", tone: "muted" },
  done: null,
  locked: { label: "Đã khoá", tone: "muted" },
};

/** Nhãn trạng thái: đã có kết quả thì hiện kết quả, chưa có thì hiện bước hiện tại. */
export function StageBadge({ item }: { item: MentorRoundItem }) {
  const stage = stageOf(item);
  if (item.round.result !== "PENDING") return <ResultBadge result={item.round.result} />;
  const badge = STAGE_BADGE[stage];
  return badge ? <span className="mtr-badge" data-tone={badge.tone}>{badge.label}</span> : null;
}

export function RoundInfo({ item, as: Title = "h3" }: { item: MentorRoundItem; as?: "h2" | "h3" }) {
  const { round } = item;
  return <div className="mtr-row-main">
    <p className="inline-flex items-center gap-1"><Building2 className="size-3.5 text-[var(--brand)]" aria-hidden="true" />{item.companyName}</p>
    <Title>Vòng {round.roundNo} · {round.name}</Title>
    <div className="mtr-row-meta">
      <span>{item.jobTitle}</span>
      {round.scheduledAt
        ? <span><Clock aria-hidden="true" />{formatTime(round.scheduledAt)} · {relativeDay(round.scheduledAt)}</span>
        : <span><CircleDashed aria-hidden="true" />Chưa hẹn lịch</span>}
    </div>
  </div>;
}

/** Một dòng vòng phỏng vấn dẫn tới thẻ đánh giá tương ứng. */
export function RoundRow({ item }: { item: MentorRoundItem }) {
  return <Link href={`/mentor/reviews?round=${item.round.id}`} className="mtr-row">
    <DateBlock value={item.round.scheduledAt} />
    <RoundInfo item={item} />
    <StageBadge item={item} />
  </Link>;
}

const RESULT_OPTIONS: { value: RoundResult; label: string; icon: typeof Clock }[] = [
  { value: "PASS", label: "Đạt", icon: CheckCircle2 },
  { value: "FAIL", label: "Không đạt", icon: XCircle },
  { value: "NO_SHOW", label: "Không tham dự", icon: XCircle },
  { value: "PENDING", label: "Chờ kết quả", icon: Clock },
];

/**
 * Khung đánh giá: kết quả Đạt / Không đạt và ghi chú tối đa 2.000 ký tự.
 * Backend chỉ nhận khi đơn còn ở bước phỏng vấn; lỗi 409 hiện thông báo và danh sách tự tải lại.
 */
export function RoundEvaluation({ item }: { item: MentorRoundItem }) {
  const { round } = item;
  const id = useId();
  const [result, setResult] = useState<RoundResult>(round.result);
  const [note, setNote] = useState(() => toEditorHtml(round.note));
  const [reason, setReason] = useState("");
  const [validationError, setValidationError] = useState("");
  const [savedAt, setSavedAt] = useState<string | null>(null);
  const save = useSaveMentorRound();
  const now = useJourneyNow(round.schedule?.endAt);
  const blockedReason = interviewResultBlockedReason(round, now);

  // Ghi chú cũ dạng văn bản thuần so theo dạng đã chuẩn hoá nên không làm form dirty oan.
  const noteChanged = normalizeRich(round.note) !== normalizeRich(note);
  const dirty = result !== round.result || noteChanged;
  const needsReason = round.result !== "PENDING" && dirty;

  function submit() {
    if (result !== "PENDING" && interviewResultBlockedReason(round)) return;
    if (needsReason && !reason.trim()) { setValidationError("Nhập lý do chỉnh sửa đánh giá."); return; }
    if (result === "NO_SHOW" && isRichEmpty(note)) { setValidationError("Nhập nhận xét khi ghi nhận Không tham dự."); return; }
    if (plainTextLength(note) > 2000) { setValidationError("Nhận xét tối đa 2000 ký tự."); return; }
    setValidationError("");
    // Không đổi ghi chú thì gửi nguyên bản cũ để tránh tạo revision giả.
    const notePayload = !noteChanged ? (round.note ?? null) : isRichEmpty(note) ? null : note;
    save.mutate({ roundId: round.id, result, note: notePayload, ...(reason.trim() ? { reason: reason.trim() } : {}) }, {
      onSuccess: () => { setSavedAt(formatTime(new Date().toISOString())); setReason(""); },
    });
  }
  function reset() {
    setResult(round.result); setNote(toEditorHtml(round.note)); setReason(""); setValidationError(""); save.reset();
  }

  return <div className="mtr-editor">
    <fieldset>
      <legend className="mtr-field-label">Kết quả vòng phỏng vấn</legend>
      <div className="mtr-results">
        {RESULT_OPTIONS.map(option => <label key={option.value} className="mtr-result" data-value={option.value}>
          <input type="radio" name={`${id}-result`} value={option.value} checked={result === option.value} disabled={save.isPending || Boolean(blockedReason && option.value !== "PENDING")}
            onChange={() => setResult(option.value)} />
          <option.icon aria-hidden="true" />{option.label}
        </label>)}
      </div>
    </fieldset>
    {blockedReason && <p role="status" className="text-sm text-muted-foreground">{blockedReason} Bạn vẫn có thể lưu ghi chú khi kết quả là Chờ kết quả.</p>}

    <RichTextEditor id={`${id}-note`} label="Nhận xét chuyên môn" value={note} onChange={setNote} maxLength={2000} disabled={save.isPending}
      placeholder="Điểm mạnh, điểm cần cải thiện và đề xuất cho vòng tiếp theo…" />

    {round.result !== "PENDING" && <label className="block text-sm font-medium">Lý do chỉnh sửa<textarea aria-label={`Lý do chỉnh sửa vòng ${round.roundNo}`} required={needsReason} maxLength={1000} value={reason} disabled={save.isPending} onChange={event => { setReason(event.target.value); setValidationError(""); }} rows={2} className="mt-2 w-full rounded-lg border border-input bg-background px-3 py-2 text-base sm:text-sm" /></label>}
    {validationError && <p role="alert" className="text-sm text-destructive">{validationError}</p>}
    {save.isError && <p role="alert" className="flex items-center gap-2 text-sm font-medium text-destructive"><AlertCircle className="size-4" aria-hidden="true" />{getErrorMessage(save.error)}</p>}

    <div className="mtr-editor-foot">
      <span className="mtr-save-state" role="status" data-tone={dirty ? "dirty" : savedAt ? "saved" : undefined}>
        {dirty ? <><CircleDashed aria-hidden="true" />Có thay đổi chưa lưu</> : savedAt ? <><CheckCircle2 aria-hidden="true" />Đã lưu lúc {savedAt}</> : null}
      </span>
      <div className="flex gap-2">
        {dirty && <Button variant="outline" disabled={save.isPending} onClick={reset}>Huỷ thay đổi</Button>}
        <Button disabled={!dirty || save.isPending || Boolean(blockedReason && result !== "PENDING")} onClick={submit}><Save aria-hidden="true" />{save.isPending ? "Đang lưu…" : "Lưu đánh giá"}</Button>
      </div>
    </div>
  </div>;
}
