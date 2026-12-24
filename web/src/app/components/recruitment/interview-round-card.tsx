"use client";

import { useId, useRef, useState, type FormEvent } from "react";
import { Dialog } from "@base-ui/react/dialog";
import { CalendarDays, ClipboardCheck, X } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { InterviewSlotManager } from "@/app/components/interviews/interview-slot-manager";
import { useJourneyNow } from "@/app/components/applications/use-journey-now";
import { interviewClock, interviewTime } from "@/app/components/interviews/interview-time";
import { interviewResultBlockedReason } from "@/app/components/interviews/interview-result-eligibility";
import { formatApplicationDate } from "@/config/application-status";
import type { InterviewRound, RoundResult, RoundRevision } from "@/interface/hr-application";
import { ApiError, getErrorMessage } from "@/services/api";
import { hrApplicationService } from "@/services/hr-application.service";
import { RichTextEditor } from "@/app/components/rich-text/rich-text-editor";
import { RichTextView } from "@/app/components/rich-text/rich-text-view";
import { isRichEmpty, normalizeRich, plainTextLength, stripHtml, toEditorHtml } from "@/lib/rich-text";

const resultLabels = { PENDING: "Chờ kết quả", PASS: "Đạt", FAIL: "Không đạt", NO_SHOW: "Không tham dự" };

function RoundResultForm({ applicationId, round, onSaved, onBusyChange }: { applicationId: string; round: InterviewRound; onSaved(): void; onBusyChange(busy: boolean): void }) {
  const noteId = useId();
  const now = useJourneyNow(round.schedule?.endAt);
  const blockedReason =interviewResultBlockedReason(round, now);
  const [result, setResult] = useState<RoundResult | "">(round.result === "PENDING" && !blockedReason ? "" : round.result);
  const [note, setNote] = useState(() => toEditorHtml(round.note));
  const [reason, setReason] = useState("");
  const noteChanged = normalizeRich(round.note) !== normalizeRich(note);
  const needsReason = round.result !== "PENDING" && (result !== round.result || noteChanged);
  const [busy, setBusy] = useState(false), [error, setError] = useState("");
  const saving = useRef(false);
  const [uncertain, setUncertain] = useState(false);
  const pending = useRef<{ submitted: { result: RoundResult; note: string | null }; before: Pick<InterviewRound, "result" | "note"> } | null>(null);
  async function reconcile() {
    if (saving.current || !pending.current) return;
    saving.current = true; setBusy(true);
    try {
      const detail = await hrApplicationService.detail(applicationId);
      const current = detail.rounds.find(item => item.id === round.id);
      const matches = (value: Pick<InterviewRound, "result" | "note">) => current && current.result === value.result && normalizeRich(current.note) === normalizeRich(value.note);
      if (matches(pending.current.submitted)) {
        pending.current = null; setUncertain(false); onSaved();
      } else if (detail.status === "INTERVIEW" && matches(pending.current.before)) {
        pending.current = null; setUncertain(false); setError("Máy chủ chưa lưu kết quả này. Bạn có thể gửi lại bản nháp.");
      } else setError("Kết quả trên máy chủ đã thay đổi. Chưa thể xác nhận lần lưu này; vui lòng kiểm tra lại.");
    } catch (reason) { setError(getErrorMessage(reason)); }
    finally { saving.current = false; setBusy(false); onBusyChange(Boolean(pending.current)); }
  }
  async function save(event: FormEvent) {
    event.preventDefault();
    if (!result || saving.current || pending.current) return;
    if (result !== "PENDING" && interviewResultBlockedReason(round)) return;
    if (needsReason && !reason.trim()) { setError("Nhập lý do chỉnh sửa đánh giá."); return; }
    if (result === "NO_SHOW" && isRichEmpty(note)) { setError("Nhập nhận xét khi ghi nhận Không tham dự."); return; }
    if (plainTextLength(note) > 2000) { setError("Ghi chú tối đa 2000 ký tự."); return; }
    const notePayload = !noteChanged ? (round.note ?? null) : isRichEmpty(note) ? null : note;
    const submitted = { result, note: notePayload,...(reason.trim() ? { reason: reason.trim() } : {}) };
    pending.current = { submitted, before: { result: round.result, note: round.note || null } };
    saving.current = true; setBusy(true); onBusyChange(true); setError("");
    try {
      await hrApplicationService.updateRound(applicationId, round.id, submitted);
      pending.current = null;
      onSaved();
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 0) {
        setUncertain(true); setError("Chưa rõ kết quả. Kiểm tra lại kết quả trước khi lưu tiếp.");
      } else { pending.current = null; setError(getErrorMessage(reason)); }
    }
    finally { saving.current = false; setBusy(false); onBusyChange(Boolean(pending.current)); }
  }
  return <form onSubmit={save} className="space-y-5">
    <div className="grid gap-5 sm:grid-cols-2">
      <label className="space-y-2 text-sm font-medium">Kết quả<SelectMenu aria-label={`Kết quả vòng ${round.roundNo}`} value={result} placeholder="Chọn kết quả" disabled={busy || uncertain || Boolean(blockedReason && round.result === "PENDING")} onValueChange={value => setResult(value as RoundResult)}
        options={[{ value: "PASS", label: "Đạt", disabled: Boolean(blockedReason) }, { value: "FAIL", label: "Không đạt", disabled: Boolean(blockedReason) }, { value: "NO_SHOW", label: "Không tham dự", disabled: Boolean(blockedReason) }, { value: "PENDING", label: "Chờ kết quả" }]} /></label>
    </div>
    {blockedReason && <p role="status" className="text-sm text-muted-foreground">{blockedReason} Bạn vẫn có thể lưu ghi chú khi kết quả là Chờ kết quả.</p>}
    <RichTextEditor id={`${noteId}-note`} label={`Ghi chú vòng ${round.roundNo}`} value={note} onChange={setNote} maxLength={2000} disabled={busy || uncertain} />
    {round.result !== "PENDING" && <label className="block space-y-2 text-sm font-medium">Lý do chỉnh sửa<textarea aria-label={`Lý do chỉnh sửa vòng ${round.roundNo}`} required={needsReason} disabled={busy || uncertain} value={reason} onChange={e => setReason(e.target.value)} maxLength={1000} rows={2} className="block w-full rounded-lg border border-input bg-background px-3 py-2 text-base sm:text-sm" /></label>}
    {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
    {uncertain && <Button type="button" variant="outline" disabled={busy} onClick={reconcile}>Kiểm tra lại kết quả</Button>}
    <div className="flex justify-end gap-3 border-t pt-4"><Dialog.Close render={<Button variant="outline" />} disabled={busy || uncertain}>Huỷ</Dialog.Close><Button type="submit" disabled={busy || uncertain || !result || Boolean(blockedReason && result !== "PENDING")}>{busy ? "Đang lưu…" : "Lưu kết quả"}</Button></div>
  </form>;
}

export function InterviewRoundCard({ applicationId, round, revisions, canEdit, onChanged, onBusyChange }: { applicationId: string; round: InterviewRound; revisions: RoundRevision[]; canEdit: boolean; onChanged(): void; onBusyChange?(busy: boolean): void }) {
  const [open, setOpen] = useState(false), [mode, setMode] = useState<"schedule" | "result">("schedule");
  const [busy, setBusy] = useState(false);
  const now = useJourneyNow(round.schedule?.endAt);
  const schedule = round.schedule?.status !== "CANCELLED" ? round.schedule : null;
  const cancelledSchedule = round.schedule?.status === "CANCELLED" ? round.schedule : null;
  const legacyScheduledAt = !round.schedule ? round.scheduledAt : null;
  const slots = round.slots?.filter(slot => slot.status === "OPEN" && Date.parse(slot.startAt) > now) ?? [];
  const completed = round.result !== "PENDING";
  const hasScheduleData = Boolean(round.schedule || round.slots?.length || legacyScheduledAt);
  const awaitingResult = !interviewResultBlockedReason(round, now);
  const status = completed ? resultLabels[round.result]
    : awaitingResult ? "Chờ đánh giá" : schedule || legacyScheduledAt ? "Đã xếp lịch" : slots.length ? "Chờ ứng viên chọn giờ" : cancelledSchedule ? "Lịch đã huỷ" : "Chờ đặt lịch";
  const tone = completed ? round.result === "PASS" ? "border-green-200 bg-green-50 text-green-800" : "border-red-200 bg-red-50 text-red-800"
    : schedule && !awaitingResult ? "border-blue-200 bg-blue-50 text-blue-800" : "border-amber-200 bg-amber-50 text-amber-800";
  function saved() { setOpen(false); onChanged(); }
  return <Dialog.Root open={open} onOpenChange={value => { if (!busy) setOpen(value); }}>
    <article className="min-w-0 rounded-xl border bg-background p-4 sm:p-5">
      <div className="flex flex-wrap items-start justify-between gap-3"><h3 className="min-w-0 break-words font-semibold text-heading">Vòng {round.roundNo} · {round.name}</h3>
        <span className={`rounded-full border px-2.5 py-1 text-xs font-semibold ${tone}`}>{status}</span></div>
      <p className="mt-2 break-all text-sm text-muted-foreground">Người phỏng vấn: {round.interviewerEmail}</p>
      <p className="mt-4 flex items-start gap-2 text-sm"><CalendarDays size={16} className="mt-0.5 shrink-0 text-muted-foreground" aria-hidden="true" /><span>{schedule ? `${interviewTime(schedule.startAt)} – ${interviewClock(schedule.endAt)} · Giờ Việt Nam`
        : legacyScheduledAt ? formatApplicationDate(legacyScheduledAt) : slots.length ? `${slots.length} khung giờ đang chờ ứng viên chọn` : cancelledSchedule ? "Chưa có lịch phỏng vấn mới" : "Chưa có lịch phỏng vấn"}</span></p>
      <div className="mt-4 flex flex-wrap items-center gap-2">
        {(canEdit && !completed || hasScheduleData) && <Dialog.Trigger render={<Button variant={hasScheduleData ? "outline" : "default"} />} onClick={() => setMode("schedule")}><CalendarDays size={16} aria-hidden="true" />{hasScheduleData ? "Xem lịch" : "Đề xuất lịch"}</Dialog.Trigger>}
        {canEdit && <Dialog.Trigger render={<Button variant={awaitingResult ? "default" : "outline"} />} onClick={() => setMode("result")}><ClipboardCheck size={16} aria-hidden="true" />{completed ? "Sửa kết quả" : "Cập nhật kết quả"}</Dialog.Trigger>}
      </div>
      <details className="mt-3 text-sm"><summary className="w-fit cursor-pointer rounded py-2 font-medium text-primary focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring">Xem chi tiết</summary>
        <div className="mt-2 space-y-3 border-t pt-3">
          {round.note && <div className="break-words"><strong>Ghi chú: </strong><RichTextView value={round.note} /></div>}
          {cancelledSchedule && <p className="text-muted-foreground">Lịch đã huỷ: {interviewTime(cancelledSchedule.startAt)} – {interviewClock(cancelledSchedule.endAt)} · Giờ Việt Nam</p>}
          {slots.map(slot => <p key={slot.id}>{interviewTime(slot.startAt)} – {interviewClock(slot.endAt)} · Chờ chọn</p>)}
          {revisions.map(item => <p key={item.id} className="break-words text-xs text-muted-foreground">{formatApplicationDate(item.createdAt)} · {resultLabels[item.oldResult]} → {resultLabels[item.newResult]}
            {item.oldNote !== item.newNote ? ` · Ghi chú: ${stripHtml(item.oldNote) || "—"} → ${stripHtml(item.newNote) || "—"}` : ""}{item.reason ? ` · Lý do: ${item.reason}` : ""} · Người sửa: {item.actorId}</p>)}
          {!round.note && !slots.length && !revisions.length && !cancelledSchedule && <p className="text-muted-foreground">Chưa có ghi chú hoặc lịch sử cập nhật.</p>}
        </div>
      </details>
    </article>
    <Dialog.Portal><Dialog.Backdrop className="fixed inset-0 z-50 bg-slate-900/40" />
      <Dialog.Popup className={`hr-theme fixed z-50 flex flex-col overflow-hidden border bg-background text-foreground shadow-xl ${mode === "schedule"
        ? "inset-y-0 right-0 h-dvh w-full sm:max-w-2xl sm:rounded-l-2xl"
        : "left-1/2 top-1/2 max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-lg -translate-x-1/2 -translate-y-1/2 rounded-2xl"}`}>
        <div className="flex shrink-0 items-start justify-between gap-4 border-b p-4 sm:p-6"><div className="min-w-0"><Dialog.Title className="text-xl font-semibold text-heading">{mode === "schedule" ? "Lịch phỏng vấn" : "Kết quả phỏng vấn"}</Dialog.Title>
          <Dialog.Description className="mt-2 break-words text-sm text-muted-foreground">Vòng {round.roundNo} · {round.name}</Dialog.Description></div>
          <Dialog.Close disabled={busy} aria-label="Đóng" className="flex size-11 shrink-0 items-center justify-center rounded-lg hover:bg-muted focus-visible:outline-2 focus-visible:outline-ring disabled:opacity-50"><X size={20} /></Dialog.Close></div>
        <div className={mode === "schedule" ? "flex min-h-0 flex-1 flex-col overflow-hidden" : "min-h-0 overflow-y-auto overscroll-contain p-4 sm:p-6"}>{open && (mode === "schedule"
          ? <InterviewSlotManager applicationId={applicationId} round={round} readOnly={!canEdit || completed} onSaved={saved} onBusyChange={value => {setBusy(value); onBusyChange?.(value);}} />
          : <RoundResultForm applicationId={applicationId} round={round} onSaved={saved} onBusyChange={value => {setBusy(value); onBusyChange?.(value);}} />)}</div>
      </Dialog.Popup>
    </Dialog.Portal>
  </Dialog.Root>;
}
