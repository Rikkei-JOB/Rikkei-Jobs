"use client";

import { useRef, useState, type FormEvent } from "react";
import { Dialog } from "@base-ui/react/dialog";
import { CalendarDays, ClipboardCheck, X } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { SlotProposalForm } from "@/app/components/interviews/slot-proposal-form";
import { useJourneyNow } from "@/app/components/applications/use-journey-now";
import { interviewClock, interviewTime } from "@/app/components/interviews/interview-time";
import { formatApplicationDate } from "@/config/application-status";
import type { InterviewRound, RoundResult, RoundRevision } from "@/interface/hr-application";
import { ApiError, getErrorMessage } from "@/services/api";
import { hrApplicationService } from "@/services/hr-application.service";

const resultLabels = { PENDING: "Chờ kết quả", PASS: "Đạt", FAIL: "Không đạt" };

function RoundResultForm({ applicationId, round, onSaved, onBusyChange }: { applicationId: string; round: InterviewRound; onSaved(): void; onBusyChange(busy: boolean): void }) {
  const [result, setResult] = useState<RoundResult | "">(round.result === "PENDING" ? "" : round.result);
  const [score, setScore] = useState(round.score?.toString() ?? "");
  const [note, setNote] = useState(round.note ?? "");
  const [busy, setBusy] = useState(false), [error, setError] = useState("");
  const saving = useRef(false);
  const [uncertain, setUncertain] = useState(false);
  const pending = useRef<{ submitted: { result: RoundResult; score: number | null; note: string | null }; before: Pick<InterviewRound, "result" | "score" | "note"> } | null>(null);
  async function reconcile() {
    if (saving.current || !pending.current) return;
    saving.current = true; setBusy(true);
    try {
      const detail = await hrApplicationService.detail(applicationId);
      const current = detail.rounds.find(item => item.id === round.id);
      const matches = (value: Pick<InterviewRound, "result" | "score" | "note">) => current && current.result === value.result && current.score === value.score && (current.note || null) === value.note;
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
    const submitted = { result, score: result === "PENDING" || score === "" ? null : Number(score), note: note.trim() || null };
    pending.current = { submitted, before: { result: round.result, score: round.score, note: round.note || null } };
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
      <label className="space-y-2 text-sm font-medium">Kết quả<SelectMenu aria-label={`Kết quả vòng ${round.roundNo}`} value={result} placeholder="Chọn kết quả" disabled={busy || uncertain} onValueChange={value => setResult(value as RoundResult)}
        options={[{ value: "PASS", label: "Đạt" }, { value: "FAIL", label: "Không đạt" }, { value: "PENDING", label: "Chờ kết quả" }]} /></label>
      <label className="space-y-2 text-sm font-medium">Điểm (0–100)<input aria-label={`Điểm vòng ${round.roundNo}`} type="number" min="0" max="100" step="0.01" disabled={busy || uncertain || !result || result === "PENDING"} value={score} onChange={e => setScore(e.target.value)} className="block min-h-11 w-full rounded-lg border border-input bg-background px-3 py-2 text-base sm:text-sm" /></label>
    </div>
    <label className="block space-y-2 text-sm font-medium">Ghi chú<textarea aria-label={`Ghi chú vòng ${round.roundNo}`} disabled={busy || uncertain} value={note} onChange={e => setNote(e.target.value)} maxLength={2000} rows={4} className="block w-full rounded-lg border border-input bg-background px-3 py-2 text-base sm:text-sm" /></label>
    {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
    {uncertain && <Button type="button" variant="outline" disabled={busy} onClick={reconcile}>Kiểm tra lại kết quả</Button>}
    <div className="flex justify-end gap-3 border-t pt-4"><Dialog.Close render={<Button variant="outline" />} disabled={busy || uncertain}>Huỷ</Dialog.Close><Button type="submit" disabled={busy || uncertain || !result}>{busy ? "Đang lưu…" : "Lưu kết quả"}</Button></div>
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
  const awaitingResult = Boolean(schedule && (schedule.status === "DONE" || Date.parse(schedule.endAt) <= now));
  const status = completed ? `${resultLabels[round.result]}${round.score != null ? ` · ${round.score}/100` : ""}`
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
        {canEdit && !completed && <Dialog.Trigger render={<Button variant={schedule || slots.length ? "outline" : "default"} />} onClick={() => setMode("schedule")}><CalendarDays size={16} aria-hidden="true" />{schedule || slots.length ? "Xem lịch" : "Đề xuất lịch"}</Dialog.Trigger>}
        {canEdit && <Dialog.Trigger render={<Button variant={awaitingResult ? "default" : "outline"} />} onClick={() => setMode("result")}><ClipboardCheck size={16} aria-hidden="true" />{completed ? "Sửa kết quả" : "Cập nhật kết quả"}</Dialog.Trigger>}
      </div>
      <details className="mt-3 text-sm"><summary className="w-fit cursor-pointer rounded py-2 font-medium text-primary focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring">Xem chi tiết</summary>
        <div className="mt-2 space-y-3 border-t pt-3">
          {round.note && <p className="whitespace-pre-wrap break-words"><strong>Ghi chú: </strong>{round.note}</p>}
          {cancelledSchedule && <p className="text-muted-foreground">Lịch đã huỷ: {interviewTime(cancelledSchedule.startAt)} – {interviewClock(cancelledSchedule.endAt)} · Giờ Việt Nam</p>}
          {slots.map(slot => <p key={slot.id}>{interviewTime(slot.startAt)} – {interviewClock(slot.endAt)} · Chờ chọn</p>)}
          {revisions.map(item => <p key={item.id} className="break-words text-xs text-muted-foreground">{formatApplicationDate(item.createdAt)} · {resultLabels[item.oldResult]} → {resultLabels[item.newResult]}
            {item.oldScore !== item.newScore ? ` · ${item.oldScore ?? "—"} → ${item.newScore ?? "—"} điểm` : ""}{item.oldNote !== item.newNote ? ` · Ghi chú: ${item.oldNote || "—"} → ${item.newNote || "—"}` : ""}</p>)}
          {!round.note && !slots.length && !revisions.length && !cancelledSchedule && <p className="text-muted-foreground">Chưa có ghi chú hoặc lịch sử cập nhật.</p>}
        </div>
      </details>
    </article>
    <Dialog.Portal><Dialog.Backdrop className="fixed inset-0 z-50 bg-slate-900/40" />
      <Dialog.Popup className={`hr-theme fixed z-50 flex flex-col overflow-hidden border bg-background text-foreground shadow-xl ${mode === "schedule"
        ? "inset-y-0 right-0 h-dvh w-full sm:max-w-xl sm:rounded-l-2xl"
        : "left-1/2 top-1/2 max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-lg -translate-x-1/2 -translate-y-1/2 rounded-2xl"}`}>
        <div className="flex shrink-0 items-start justify-between gap-4 border-b p-4 sm:p-6"><div className="min-w-0"><Dialog.Title className="text-xl font-semibold text-heading">{mode === "schedule" ? "Lịch phỏng vấn" : "Kết quả phỏng vấn"}</Dialog.Title>
          <Dialog.Description className="mt-2 break-words text-sm text-muted-foreground">Vòng {round.roundNo} · {round.name}</Dialog.Description></div>
          <Dialog.Close disabled={busy} aria-label="Đóng" className="flex size-11 shrink-0 items-center justify-center rounded-lg hover:bg-muted focus-visible:outline-2 focus-visible:outline-ring disabled:opacity-50"><X size={20} /></Dialog.Close></div>
        <div className="min-h-0 overflow-y-auto overscroll-contain p-4 sm:p-6">{open && (mode === "schedule"
          ? <SlotProposalForm applicationId={applicationId} round={round} onSaved={saved} onBusyChange={value => {setBusy(value); onBusyChange?.(value);}} />
          : <RoundResultForm applicationId={applicationId} round={round} onSaved={saved} onBusyChange={value => {setBusy(value); onBusyChange?.(value);}} />)}</div>
      </Dialog.Popup>
    </Dialog.Portal>
  </Dialog.Root>;
}
