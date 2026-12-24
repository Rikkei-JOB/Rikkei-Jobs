import type { InterviewSlot, SlotInput } from "@/interface/interview";
import { localInterviewInstant } from "./interview-time";

export interface SlotDraft { key: string; id?: string; date: string; start: string; duration: number; originalStartAt?: string; originalEndAt?: string }
export function vietnamLocal(value: string | number) { return new Date(new Date(value).getTime() + 7 * 3600000).toISOString().slice(0, 16); }
export function slotDraft(slot: Pick<InterviewSlot, "id" | "startAt" | "endAt">): SlotDraft {
  const local = vietnamLocal(slot.startAt);
  return { key: slot.id, id: slot.id, date: local.slice(0, 10), start: local.slice(11), duration: (Date.parse(slot.endAt) - Date.parse(slot.startAt)) / 60000, originalStartAt: slot.startAt, originalEndAt: slot.endAt };
}
export function draftInput(row: SlotDraft): SlotInput & { id?: string } {
  if (!row.date || !row.start) throw new RangeError("Nhập đủ ngày và giờ bắt đầu.");
  const originalStart = row.originalStartAt && vietnamLocal(row.originalStartAt) === `${row.date}T${row.start}`;
  const startAt = originalStart ? row.originalStartAt! : localInterviewInstant(`${row.date}T${row.start}`);
  if (originalStart && row.originalEndAt && row.duration === (Date.parse(row.originalEndAt) - Date.parse(startAt)) / 60000)
    return { ...(row.id ? { id: row.id } : {}), startAt, endAt: row.originalEndAt };
  return { ...(row.id ? { id: row.id } : {}), startAt, endAt: new Date(Date.parse(startAt) + row.duration * 60000).toISOString() };
}
export function draftSignature(row: SlotDraft) { return JSON.stringify([row.date, row.start, row.duration]); }
export function blankSlot(date: string, start = "", duration = 60): SlotDraft { return { key: crypto.randomUUID(), date, start, duration }; }
