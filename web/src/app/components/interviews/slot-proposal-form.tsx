"use client";
import { useRef, useState } from "react";
import { Button } from "@/app/components/ui/button";
import type { InterviewRound } from "@/interface/hr-application";
import { ApiError, getErrorMessage } from "@/services/api";
import { interviewService } from "@/services/interview.service";
import { hrApplicationService } from "@/services/hr-application.service";
import type { SlotInput } from "@/interface/interview";
import { interviewTime, localInterviewInstant } from "./interview-time";
function scheduleSnapshot(round: InterviewRound) {
  return JSON.stringify({
    slots: (round.slots ?? []).map(slot => [slot.id, slot.status, Date.parse(slot.startAt), Date.parse(slot.endAt)]).sort((a, b) => String(a[0]).localeCompare(String(b[0]))),
    schedule: round.schedule ? [round.schedule.id, round.schedule.slotId, round.schedule.status, Date.parse(round.schedule.startAt), Date.parse(round.schedule.endAt)] : null,
  });
}
export function SlotProposalForm({ applicationId, round, onSaved, onBusyChange }: { applicationId: string; round: InterviewRound; onSaved: () => void; onBusyChange?(busy: boolean): void }) {
  const [rows, setRows] = useState([{ start: "", end: "" }]);
  const [acknowledged, setAcknowledged] = useState(false), [busy, setBusy] = useState(false), [error, setError] = useState(""), [success, setSuccess] = useState("");
  const inFlight = useRef(false);
  const [uncertain, setUncertain] = useState(false);
  const pending = useRef<{ slots: SlotInput[]; before: string; ids: string[]; scheduleId?: string } | null>(null);
  const previous = Boolean(round.slots?.length || round.schedule);
  async function reconcile() {
    if (inFlight.current || !pending.current) return;
    inFlight.current = true; setBusy(true);
    try {
      const detail = await hrApplicationService.detail(applicationId);
      const current = detail.rounds.find(item => item.id === round.id);
      const submitted = pending.current;
      const sameTime = (a: SlotInput, b: SlotInput) => Date.parse(a.startAt) === Date.parse(b.startAt) && Date.parse(a.endAt) === Date.parse(b.endAt);
      const added = current?.slots?.filter(slot => !submitted.ids.includes(slot.id) && slot.status !== "CANCELLED") ?? [];
      const matches = added.length === submitted.slots.length && submitted.slots.every(slot => added.some(saved => sameTime(slot, saved)));
      const scheduled = current?.schedule && current.schedule.id !== submitted.scheduleId && current.schedule.status !== "CANCELLED" && submitted.slots.length === 1 && sameTime(submitted.slots[0], current.schedule);
      if (current && (matches || scheduled)) {
        pending.current = null; setUncertain(false); setSuccess("Đã kiểm tra và xác nhận đề xuất đã lưu."); setAcknowledged(false); onSaved();
      } else if (current && detail.status === "INTERVIEW" && scheduleSnapshot(current) === submitted.before) {
        pending.current = null; setUncertain(false); setError("Máy chủ chưa lưu đề xuất này. Bạn có thể gửi lại bản nháp.");
      } else setError("Lịch trên máy chủ đã thay đổi. Chưa xác nhận được đề xuất này; vui lòng kiểm tra lại.");
    } catch (reason) { setError(getErrorMessage(reason)); }
    finally { inFlight.current = false; setBusy(false); onBusyChange?.(Boolean(pending.current)); }
  }
  function change(index: number, field: "start" | "end", value: string) { setRows(current => current.map((r, i) => i === index ? { ...r, [field]: value } : r)); setSuccess(""); }
  async function submit() {
    if (inFlight.current || pending.current) return; setError(""); setSuccess("");
    try {
      const slots = rows.map(r => ({ startAt: localInterviewInstant(r.start), endAt: localInterviewInstant(r.end) }));
      if (slots.some(s => Date.parse(s.startAt) <= Date.now() || Date.parse(s.endAt) - Date.parse(s.startAt) < 1800000)) { setError("Mỗi khung phải ở tương lai và dài ít nhất 30 phút."); return; }
      const sorted = [...slots].sort((a, b) => Date.parse(a.startAt) - Date.parse(b.startAt));
      if (sorted.some((s, i) => i > 0 && Date.parse(s.startAt) < Date.parse(sorted[i - 1].endAt))) { setError("Các khung giờ không được chồng lấn."); return; }
      if (previous && !acknowledged) { setError("Vui lòng xác nhận huỷ lịch và các khung cũ."); return; }
      inFlight.current = true; setBusy(true); onBusyChange?.(true);
      pending.current = { slots, before: scheduleSnapshot(round), ids: round.slots?.map(slot => slot.id) ?? [], scheduleId: round.schedule?.id };
      await (previous ? interviewService.reschedule(round.id, slots) : interviewService.propose(round.id, slots));
      pending.current = null;
      setSuccess("Đã gửi đề xuất giờ cho ứng viên."); setAcknowledged(false); onSaved();
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 0) {
        setUncertain(true); setError("Chưa rõ kết quả. Kiểm tra lại kết quả trước khi gửi tiếp.");
      } else { pending.current = null; setError(reason instanceof RangeError ? "Vui lòng nhập đủ thời gian bắt đầu và kết thúc." : getErrorMessage(reason)); }
    }
    finally { inFlight.current = false; setBusy(false); onBusyChange?.(Boolean(pending.current)); }
  }
  return <div className="space-y-4">
    <h4 className="font-semibold text-heading">Đề xuất giờ phỏng vấn</h4><p className="text-sm text-muted-foreground">Chọn 1–5 khung giờ, mỗi khung ít nhất 30 phút. Giờ Việt Nam (UTC+07:00).</p>
    {round.schedule && <p className="text-sm">Lịch: {interviewTime(round.schedule.startAt)} · {({ SCHEDULED: "Đã xác nhận", DONE: "Đã hoàn thành", CANCELLED: "Đã huỷ" })[round.schedule.status]}</p>}
    {round.slots?.filter(s => s.status === "OPEN").map(s => <p key={s.id} className="text-sm">Đang chờ chọn: {interviewTime(s.startAt)} – {interviewTime(s.endAt)}</p>)}
    {rows.map((r, i) => <div key={i} className="grid gap-3 sm:grid-cols-[1fr_1fr_auto]">
      <label className="min-w-0 text-sm font-medium">Bắt đầu khung {i + 1}<input aria-label={`Bắt đầu khung ${i + 1}`} type="datetime-local" value={r.start} onChange={e => change(i, "start", e.target.value)} disabled={busy || uncertain} className="mt-2 min-h-11 w-full min-w-0 rounded-lg border border-input bg-background p-2 text-base sm:text-sm" /></label>
      <label className="min-w-0 text-sm font-medium">Kết thúc khung {i + 1}<input aria-label={`Kết thúc khung ${i + 1}`} type="datetime-local" value={r.end} onChange={e => change(i, "end", e.target.value)} disabled={busy || uncertain} className="mt-2 min-h-11 w-full min-w-0 rounded-lg border border-input bg-background p-2 text-base sm:text-sm" /></label>
      <Button variant="outline" className="self-end" disabled={rows.length === 1 || busy || uncertain} onClick={() => setRows(rows.filter((_, index) => index !== i))} aria-label={`Xoá khung ${i + 1}`}>Xoá</Button>
    </div>)}
    <Button variant="outline" disabled={busy || uncertain || rows.length >= 5} onClick={() => setRows([...rows, { start: "", end: "" }])}>Thêm khung giờ</Button>
    {previous && <label className="flex items-start gap-2 text-sm"><input type="checkbox" checked={acknowledged} disabled={busy || uncertain} onChange={e => setAcknowledged(e.target.checked)} />Tôi hiểu khi gửi, lịch và các khung cũ sẽ bị huỷ ngay; ứng viên phải chọn lại.</label>}
    {error && <p role="alert" className="text-sm text-red-700">{error}</p>}{success && <p role="status" className="text-sm text-green-700">{success}</p>}
    {uncertain && <Button variant="outline" disabled={busy} onClick={reconcile}>Kiểm tra lại kết quả</Button>}
    <div><Button disabled={busy || uncertain} onClick={submit}>{busy ? "Đang gửi…" : previous ? "Đổi lịch" : "Gửi đề xuất"}</Button></div>
  </div>;
}
