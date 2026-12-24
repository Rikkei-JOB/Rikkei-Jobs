"use client";

import { useRef, useState } from "react";
import { CalendarDays, CalendarSync, Check, CircleCheck, Globe2, Plus, Undo2 } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { useJourneyNow } from "@/app/components/applications/use-journey-now";
import type { InterviewRound } from "@/interface/hr-application";
import type { ManageInterviewSlots } from "@/interface/interview";
import { ApiError, getErrorMessage } from "@/services/api";
import { interviewService } from "@/services/interview.service";
import { hrApplicationService } from "@/services/hr-application.service";
import { blankSlot, draftInput, draftSignature, slotDraft, vietnamLocal, type SlotDraft } from "./slot-draft";
import { dayLabel, interviewClock, interviewTime, shiftDay } from "./interview-time";
import { InterviewSlotRow } from "./interview-slot-row";

const futureRows = (round: InterviewRound, now: number) => (round.slots ?? []).filter(s => s.status === "OPEN" && Date.parse(s.startAt) > now).map(slotDraft);
const scheduleId = (round: InterviewRound) => round.schedule?.status === "SCHEDULED" ? round.schedule.id : null;

export function InterviewSlotManager({ applicationId, round, onSaved, onBusyChange, readOnly = false }: { applicationId: string; round: InterviewRound; onSaved(): void; onBusyChange?(busy: boolean): void; readOnly?: boolean }) {
  const now = useJourneyNow([...(round.slots ?? []).map(s => s.startAt), ...(round.schedule ? [round.schedule.startAt] : [])]);
  const [baseline] = useState(() => futureRows(round, Date.now()));
  const [rows, setRows] = useState<SlotDraft[]>(() => baseline.length ? baseline : scheduleId(round) || readOnly ? [] : [blankSlot(vietnamLocal(Date.now()).slice(0, 10))]);
  const [editing, setEditing] = useState<string | null>(() => rows.length === 1 && !rows[0].id ? rows[0].key : null);
  const beforeEdit = useRef<SlotDraft | null>(null);
  const [removed, setRemoved] = useState<{ row: SlotDraft; index: number } | null>(null);
  const [rescheduling, setRescheduling] = useState(false), [reason, setReason] = useState(""), [acknowledged, setAcknowledged] = useState(false);
  const [confirmEmpty, setConfirmEmpty] = useState(false), [busy, setBusy] = useState(false), [uncertain, setUncertain] = useState(false), [stale, setStale] = useState(false), [error, setError] = useState("");
  const pending = useRef<ManageInterviewSlots | null>(null), inFlight = useRef(false);
  const booked = round.schedule?.status === "SCHEDULED" ? round.schedule : null;
  const started = Boolean(booked && Date.parse(booked.startAt) <= now);
  const disabled = busy || uncertain || stale || started || readOnly;
  const activeRows = rows.filter(r => !r.id || editing === r.key || draftSignature(r) !== draftSignature(baseline.find(b => b.key === r.key) ?? r) || Date.parse(draftInput(r).startAt) > now);
  const baseRows = baseline.filter(r => Date.parse(draftInput(r).startAt) > now);
  const changeOf = (row: SlotDraft): "added" | "edited" | "" => { const old = baseline.find(b => b.key === row.key); return !old || rescheduling ? "added" : draftSignature(old) !== draftSignature(row) ? "edited" : ""; };
  const added = activeRows.filter(r => changeOf(r) === "added").length, edited = activeRows.filter(r => changeOf(r) === "edited").length;
  const deleted = rescheduling ? 0 : baseRows.filter(b => !rows.some(r => r.key === b.key)).length;
  const dirty = added + edited + deleted > 0 || rescheduling;
  const groups = [...new Set(activeRows.map(r => r.date))].sort();
  const history = (round.slots ?? []).filter(s => s.status !== "OPEN" || Date.parse(s.startAt) <= now);
  function update(key: string, change: Partial<SlotDraft>) { setRows(value => value.map(r => r.key === key ? { ...r, ...change } : r)); setError(""); setConfirmEmpty(false); }
  function edit(row: SlotDraft) { beforeEdit.current = { ...row }; setEditing(row.key); }
  function validate() {
    const payload = activeRows.map(draftInput);
    if (activeRows.some(r => !Number.isFinite(r.duration) || r.duration < 30) || payload.some(s => Date.parse(s.startAt) <= Date.now())) throw new RangeError("Khung giờ phải ở tương lai và dài ít nhất 30 phút.");
    const sorted = [...payload].sort((a, b) => Date.parse(a.startAt) - Date.parse(b.startAt));
    if (sorted.some((s, i) => i > 0 && Date.parse(s.startAt) < Date.parse(sorted[i - 1].endAt))) throw new RangeError("Các khung giờ không được chồng lấn.");
    return payload;
  }
  function finishEdit() { try { validate(); setEditing(null); setError(""); } catch (e) { setError(e instanceof RangeError ? e.message : getErrorMessage(e)); } }
  function cancelEdit() { if (beforeEdit.current) update(beforeEdit.current.key, beforeEdit.current); else setRows(value => value.filter(r => r.key !== editing)); setEditing(null); }
  function add(date?: string, duplicate?: SlotDraft) {
    if (activeRows.length >= 5) return;
    const target = date || activeRows.at(-1)?.date || vietnamLocal(now).slice(0, 10);
    const sameDay = activeRows.filter(r => r.date === target && r.start).sort((a, b) => a.start.localeCompare(b.start));
    let start = duplicate?.start ?? (sameDay.length ? vietnamLocal(draftInput(sameDay.at(-1)!).endAt).slice(11) : "09:00");
    if (target === vietnamLocal(now).slice(0, 10) && Date.parse(`${target}T${start}+07:00`) <= now) start = "";
    const row = blankSlot(target, start, duplicate?.duration ?? 60); setRows(value => [...value, row]); beforeEdit.current = null; setEditing(row.key); setError(""); setConfirmEmpty(false);
  }
  function remove(row: SlotDraft) { setRemoved({ row, index: rows.indexOf(row) }); setRows(value => value.filter(r => r.key !== row.key)); setConfirmEmpty(false); }
  function reset() { setRows(baseline.map(r => ({ ...r }))); setEditing(null); setRemoved(null); setError(""); setConfirmEmpty(false); setRescheduling(false); setReason(""); setAcknowledged(false); }
  function startRescheduling() { if (!booked || started) return; const row = { ...slotDraft({ id: "", startAt: booked.startAt, endAt: booked.endAt }), key: crypto.randomUUID(), id: undefined }; setRows([row]); beforeEdit.current = null; setEditing(row.key); setRescheduling(true); setError(""); }
  async function reconcile() {
    if (inFlight.current || !pending.current) return;
    inFlight.current = true; setBusy(true);
    try {
      const detail = await hrApplicationService.detail(applicationId);
      const current = detail.rounds.find(r => r.id === round.id);
      if (current?.slotMutationId === pending.current.mutationId) { pending.current = null; setUncertain(false); onSaved(); }
      else if (current && detail.status === "INTERVIEW" && (current.slotMutationId ?? null) === pending.current.expectedMutationId && scheduleId(current) === pending.current.expectedScheduleId && current.result === "PENDING") {
        pending.current = null; setUncertain(false); setError("Máy chủ chưa lưu thay đổi này. Bạn có thể gửi lại bản nháp.");
      } else { pending.current = null; setUncertain(false); setStale(true); setError("Lịch trên máy chủ đã thay đổi. Tải lịch mới trước khi tiếp tục."); }
    } catch (e) { setError(getErrorMessage(e)); }
    finally { inFlight.current = false; setBusy(false); onBusyChange?.(Boolean(pending.current)); }
  }
  async function save(emptyConfirmed = false) {
    if (inFlight.current || disabled || !dirty) return;
    let payload: ManageInterviewSlots;
    try {
      const slots = validate();
      if (rescheduling && (!reason.trim() || !acknowledged)) throw new RangeError("Nhập lý do và xác nhận đổi lịch trước khi lưu.");
      if (rescheduling && !slots.length) throw new RangeError("Đổi lịch cần ít nhất một khung giờ mới.");
      if (!slots.length && !emptyConfirmed) { setConfirmEmpty(true); return; }
      payload = { mutationId: crypto.randomUUID(), expectedMutationId: round.slotMutationId ?? null, expectedScheduleId: booked?.id ?? null, slots, reason: rescheduling ? reason.trim() : null, confirmEmpty: emptyConfirmed };
    } catch (e) { setError(e instanceof RangeError ? e.message : getErrorMessage(e)); return; }
    pending.current = payload; inFlight.current = true; setBusy(true); onBusyChange?.(true); setError("");
    try { await interviewService.manage(round.id, payload); pending.current = null; onSaved(); }
    catch (e) {
      setError(getErrorMessage(e));
      if (e instanceof ApiError && e.status === 0) { setUncertain(true); setError("Chưa rõ kết quả. Kiểm tra lại kết quả trước khi gửi tiếp."); }
      else { pending.current = null; if (e instanceof ApiError && e.status === 409) setStale(true); }
    } finally { inFlight.current = false; setBusy(false); onBusyChange?.(Boolean(pending.current)); }
  }
  return <div className="flex min-h-0 flex-1 flex-col">
    <div className="min-h-0 flex-1 space-y-5 overflow-y-auto overscroll-contain p-4 sm:p-6">
      <p className="flex items-center gap-2 text-xs text-muted-foreground"><Globe2 size={14} aria-hidden="true" />Giờ Việt Nam · UTC+7</p>
      {booked && !rescheduling ? <section className="space-y-3 rounded-xl border bg-background p-4">
        <span className="inline-flex items-center gap-2 rounded-full bg-green-50 px-2.5 py-1 text-xs text-green-800"><CircleCheck size={14} aria-hidden="true" />Đã xác nhận</span>
        <p className="font-medium">{interviewTime(booked.startAt)} – {interviewClock(booked.endAt)}</p><p className="text-sm text-muted-foreground">Ứng viên đã chọn khung giờ này.</p>
        {!readOnly && <Button variant="outline" disabled={started || busy || uncertain} onClick={startRescheduling}><CalendarSync size={16} aria-hidden="true" />Đổi lịch phỏng vấn</Button>}
        {started && <p className="text-sm text-muted-foreground">Lịch đã bắt đầu hoặc kết thúc, chỉ có thể xem.</p>}
      </section> : <>
        <div className="flex flex-wrap items-center justify-between gap-2"><span className="text-xs text-amber-800">{rescheduling ? "Đang soạn đề xuất đổi lịch" : "Chờ ứng viên chọn giờ"}</span><span className="text-xs text-muted-foreground">{activeRows.length} / 5 khung giờ</span></div>
        <div className="flex flex-wrap items-start justify-between gap-3"><div><h4 className="font-semibold">Khung giờ đề xuất</h4><p className="mt-1 text-xs text-muted-foreground">{readOnly ? "Chỉ xem thông tin và lịch sử." : "Thời lượng tối thiểu 30 phút."}</p></div>{!readOnly && <Button variant="outline" disabled={disabled || activeRows.length >= 5} onClick={() => add()}><Plus size={16} aria-hidden="true" />Thêm khung giờ</Button>}</div>
        {groups.map(date => <section key={date} className="min-w-0 space-y-3"><h5 className="flex items-center gap-2 text-sm font-medium"><CalendarDays size={16} className="text-muted-foreground" aria-hidden="true" />{date ? dayLabel(date) : "Chọn ngày phỏng vấn"}</h5>
          {[...activeRows].filter(r => r.date === date).sort((a, b) => a.start.localeCompare(b.start)).map(row => <InterviewSlotRow key={row.key} row={row} index={rows.indexOf(row)} editing={!readOnly && editing === row.key} readOnly={readOnly} status={changeOf(row)} disabled={disabled} atLimit={activeRows.length >= 5} today={vietnamLocal(now).slice(0, 10)} onEdit={() => edit(row)} onChange={change => update(row.key, change)} onDone={finishEdit} onCancel={cancelEdit} onDelete={() => remove(row)} onDuplicate={() => add(shiftDay(row.date, 1), row)} />)}
          {!readOnly && <Button variant="ghost" className="text-primary" disabled={disabled || activeRows.length >= 5} onClick={() => add(date)}><Plus size={16} aria-hidden="true" />Thêm khung cùng ngày</Button>}
        </section>)}
        {!activeRows.length && <p className="py-5 text-center text-sm text-muted-foreground">Chưa có khung giờ đề xuất.</p>}
        {removed && <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-muted p-3 text-sm"><span>Đã xoá khung {removed.row.start || "chưa nhập giờ"}.</span><Button variant="ghost" disabled={disabled || activeRows.length >= 5} onClick={() => { setRows(value => [...value.slice(0, removed.index), removed.row, ...value.slice(removed.index)]); setRemoved(null); setConfirmEmpty(false); }}><Undo2 size={14} aria-hidden="true" />Hoàn tác</Button></div>}
        {rescheduling && <section className="space-y-3 rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-950"><p>Lịch hiện tại được giữ nguyên cho đến khi lưu đề xuất mới thành công.</p><label className="block font-medium">Lý do đổi lịch<textarea aria-label="Lý do đổi lịch" rows={3} maxLength={1000} disabled={disabled} value={reason} onChange={e => setReason(e.target.value)} className="mt-2 block w-full rounded-lg border border-input bg-background px-3 py-2 text-base text-foreground sm:text-sm" /></label><label className="flex items-start gap-2"><input type="checkbox" className="mt-1 size-4 shrink-0 accent-primary" checked={acknowledged} disabled={disabled} onChange={e => setAcknowledged(e.target.checked)} />Lịch hiện tại chỉ bị huỷ khi lưu thành công; ứng viên phải chọn lại.</label></section>}
      </>}
      {history.length > 0 && <details className="border-t pt-4 text-sm"><summary className="cursor-pointer py-2 font-medium text-primary">Lịch sử khung giờ ({history.length})</summary><ol className="mt-2 space-y-3">{history.map(s => <li key={s.id} className="space-y-1 rounded-lg bg-muted p-3"><p>{interviewTime(s.startAt)} – {interviewClock(s.endAt)}</p><p className="text-xs text-muted-foreground">{s.status === "PICKED" ? "Đã được chọn" : s.status === "OPEN" ? "Đã hết hạn" : s.replacedBy ? "Đã thay thế bằng khung mới" : "Đã huỷ"}{s.cancelledAt ? ` · ${interviewTime(s.cancelledAt)}` : ""}</p>{s.cancelledBy && <p className="break-all text-xs text-muted-foreground">Người thao tác: {s.cancelledBy}</p>}{s.cancelReason && <p className="whitespace-pre-wrap text-xs text-muted-foreground">Lý do: {s.cancelReason}</p>}</li>)}</ol></details>}
      {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
      {uncertain && <Button variant="outline" disabled={busy} onClick={reconcile}>Kiểm tra lại kết quả</Button>}
      {stale && <Button variant="outline" disabled={busy} onClick={onSaved}>Tải lịch mới và bỏ bản nháp</Button>}
    </div>
    {!readOnly && (!booked || rescheduling) && <footer className="shrink-0 space-y-3 border-t bg-background p-4 sm:px-6">
      {started && <p role="status" className="text-sm text-muted-foreground">Lịch đã bắt đầu; không thể lưu thay đổi.</p>}
      {confirmEmpty && <div className="space-y-2 rounded-lg bg-amber-50 p-3 text-sm text-amber-950"><p>Xoá hết khung giờ? Ứng viên sẽ không còn giờ để chọn.</p><div className="flex flex-wrap gap-2"><Button variant="outline" disabled={disabled} onClick={() => setConfirmEmpty(false)}>Tiếp tục chỉnh sửa</Button><Button disabled={disabled} onClick={() => save(true)}>Xác nhận xoá hết</Button></div></div>}
      <div className="flex flex-wrap items-center justify-between gap-3"><div><p className="text-sm font-medium">{dirty ? [added ? `Thêm ${added}` : "", edited ? `Sửa ${edited}` : "", deleted ? `Xoá ${deleted}` : ""].filter(Boolean).join(" · ") || "Đổi lịch phỏng vấn" : "Không có thay đổi chưa lưu"}</p><p className="mt-1 text-xs text-muted-foreground">Các khung không chỉnh sửa được giữ nguyên.</p></div><div className="ml-auto flex gap-2"><Button variant="outline" disabled={disabled || !dirty} onClick={reset}>Huỷ thay đổi</Button><Button disabled={disabled || !dirty} onClick={() => save()}><Check size={16} aria-hidden="true" />{busy ? "Đang lưu…" : "Lưu thay đổi"}</Button></div></div>
    </footer>}
  </div>;
}
