"use client";

import { Check, Clock3, Copy, Pencil, Trash2 } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { draftInput, type SlotDraft } from "./slot-draft";
import { interviewClock } from "./interview-time";

export function InterviewSlotRow({ row, index, editing, status, disabled, atLimit, today, readOnly, onEdit, onChange, onDone, onCancel, onDelete, onDuplicate }: {
  row: SlotDraft; index: number; editing: boolean; status: "added" | "edited" | ""; disabled: boolean; atLimit: boolean; today: string;
  readOnly?: boolean;
  onEdit(): void; onChange(change: Partial<SlotDraft>): void; onDone(): void; onCancel(): void; onDelete(): void; onDuplicate(): void;
}) {
  let end = "—";
  try { const input = draftInput(row); end = interviewClock(input.endAt); if (row.start && end < row.start) end += " (ngày sau)"; } catch { /* Incomplete drafts are validated before save. */ }
  const durationOptions = [...new Set([30, 45, 60, 90, row.duration])].sort((a, b) => a - b).map(value => ({ value: String(value), label: `${value} phút` }));
  return <div className={`min-w-0 rounded-xl border p-4 ${editing ? "border-primary bg-primary/5" : "bg-background"}`}>
    <div className="flex flex-wrap items-center gap-2">
      <Clock3 size={16} className="shrink-0 text-muted-foreground" aria-hidden="true" /><span className="font-medium tabular-nums">{row.start || "—"} – {end}</span><span className="text-xs text-muted-foreground">{row.duration} phút</span>
      {status && <span className={`rounded-full px-2 py-0.5 text-xs ${status === "added" ? "bg-green-50 text-green-800" : "bg-primary/10 text-primary"}`}>{status === "added" ? "Thêm mới" : "Đã sửa"}</span>}
      {!editing && !readOnly && <div className="flex w-full flex-wrap items-center gap-1 sm:ml-auto sm:w-auto">
        <Button size="sm" variant="ghost" disabled={disabled} onClick={onEdit}><Pencil size={14} aria-hidden="true" />Sửa</Button>
        <Button size="sm" variant="ghost" disabled={disabled || atLimit} onClick={onDuplicate}><Copy size={14} aria-hidden="true" />Nhân bản</Button>
        <Button size="sm" variant="ghost" disabled={disabled} className="text-destructive" onClick={onDelete}><Trash2 size={14} aria-hidden="true" />Xoá</Button>
      </div>}
    </div>
    {editing && <>
      <div className="mt-4 grid min-w-0 grid-cols-2 gap-3 sm:grid-cols-3">
        <label className="col-span-2 min-w-0 space-y-2 text-xs text-muted-foreground sm:col-span-1">Ngày phỏng vấn<input aria-label={`Ngày phỏng vấn khung ${index + 1}`} type="date" min={today} value={row.date} disabled={disabled} onChange={e => onChange({ date: e.target.value })} className="block min-h-11 w-full min-w-0 rounded-lg border border-input bg-background px-3 py-2 text-base text-foreground sm:text-sm" /></label>
        <label className="min-w-0 space-y-2 text-xs text-muted-foreground">Giờ bắt đầu<input aria-label={`Giờ bắt đầu khung ${index + 1}`} type="time" step={900} value={row.start} disabled={disabled} onChange={e => onChange({ start: e.target.value })} className="block min-h-11 w-full min-w-0 rounded-lg border border-input bg-background px-3 py-2 text-base text-foreground sm:text-sm" /></label>
        <label className="min-w-0 space-y-2 text-xs text-muted-foreground">Thời lượng<SelectMenu aria-label={`Thời lượng khung ${index + 1}`} value={String(row.duration)} options={durationOptions} disabled={disabled} onValueChange={value => onChange({ duration: Number(value) })} /></label>
      </div>
      <div className="mt-4 flex flex-wrap items-center justify-between gap-3"><p className="text-xs text-muted-foreground">Kết thúc lúc <strong className="font-medium text-foreground">{end}</strong> · tự tính</p><div className="flex gap-2"><Button variant="outline" disabled={disabled} onClick={onCancel}>Huỷ sửa</Button><Button disabled={disabled} onClick={onDone}><Check size={16} aria-hidden="true" />Xong</Button></div></div>
    </>}
  </div>;
}
