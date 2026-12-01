"use client";

import { useRef, useState } from "react";
import { Button } from "@/app/components/ui/button";
import type { HrApplicationDetail } from "@/interface/hr-application";
import { ApiError, getErrorMessage } from "@/services/api";
import { hrApplicationService } from "@/services/hr-application.service";
import { InterviewRoundCard } from "./interview-round-card";

export function InterviewRounds({ application, readOnly, onChanged, onBusyChange }: { application: HrApplicationDetail; readOnly: boolean; onChanged: () => void; onBusyChange?(busy: boolean): void }) {
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [uncertain, setUncertain] = useState(false);
  const [roundBusy, setRoundBusy] = useState(false);
  const saving = useRef(false);
  const pending = useRef<{ ids: string[]; name: string; interviewerEmail: string } | null>(null);
  const canEdit = !readOnly && application.status === "INTERVIEW";
  async function reconcile() {
    if (saving.current || !pending.current) return;
    saving.current = true; setBusy(true);
    try {
      const current = await hrApplicationService.detail(application.id);
      const submitted = pending.current;
      const added = current.rounds.filter(round => !submitted.ids.includes(round.id));
      const matches = added.filter(round => round.name.trim() === submitted.name && round.interviewerEmail.toLowerCase() === submitted.interviewerEmail.toLowerCase());
      if (matches.length === 1) {
        pending.current = null; setUncertain(false); setName(""); setEmail(""); setError(""); onChanged();
      } else if (!added.length && current.status === "INTERVIEW" && current.rounds.length === submitted.ids.length && current.rounds.every(round => submitted.ids.includes(round.id))) {
        pending.current = null; setUncertain(false); setError("Máy chủ chưa lưu vòng này. Bạn có thể gửi lại bản nháp.");
      } else setError("Chưa xác định được vòng đã lưu. Vui lòng kiểm tra lại trước khi gửi tiếp.");
    } catch (reason) { setError(getErrorMessage(reason)); }
    finally { saving.current = false; setBusy(false); onBusyChange?.(Boolean(pending.current)); }
  }
  async function add() {
    if (saving.current || pending.current || roundBusy) return;
    saving.current = true;
    pending.current = { ids: application.rounds.map(round => round.id), name: name.trim(), interviewerEmail: email.trim() };
    setBusy(true); onBusyChange?.(true); setError("");
    try {
      await hrApplicationService.createRound(application.id, {
        name: name.trim(), interviewerEmail: email.trim(),
      });
      pending.current = null; setName(""); setEmail(""); onChanged();
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 0) {
        setUncertain(true); setError("Chưa rõ kết quả. Kiểm tra lại kết quả trước khi gửi lại.");
      } else { pending.current = null; setError(getErrorMessage(reason)); }
    }
    finally { saving.current = false; setBusy(false); onBusyChange?.(Boolean(pending.current)); }
  }
  return <section className="rounded-xl border bg-background p-5"><h2 className="text-lg font-semibold">Vòng phỏng vấn</h2>
    {application.rounds.length === 0 && <p className="mt-3 text-sm text-muted-foreground">Chưa có vòng phỏng vấn.</p>}
    <div className="mt-4 space-y-4">{application.rounds.map(round => <InterviewRoundCard key={round.id} applicationId={application.id} round={round} revisions={application.roundRevisions.filter(item => item.roundId === round.id)} canEdit={canEdit && !busy && !uncertain} onBusyChange={value => { setRoundBusy(value); onBusyChange?.(value); }} onChanged={onChanged} />)}</div>
    {canEdit && <div className="mt-6 grid gap-3 border-t pt-5 sm:grid-cols-3"><h3 className="font-medium sm:col-span-3">Thêm vòng phỏng vấn</h3>
      <label className="text-sm">Tên vòng<input aria-label="Tên vòng" disabled={busy || uncertain || roundBusy} value={name} onChange={e => setName(e.target.value)} maxLength={200} className="mt-1 w-full rounded-lg border bg-background px-3 py-2" /></label>
      <label className="text-sm">Email người phỏng vấn<input aria-label="Email người phỏng vấn" disabled={busy || uncertain || roundBusy} type="email" value={email} onChange={e => setEmail(e.target.value)} className="mt-1 w-full rounded-lg border bg-background px-3 py-2" /></label>
      {error && <p role="alert" className="text-sm text-red-700 sm:col-span-3">{error}</p>}
      {uncertain && <Button variant="outline" disabled={busy} onClick={reconcile}>Kiểm tra lại kết quả</Button>}
      <Button disabled={busy || uncertain || roundBusy || !name.trim() || !email.trim()} onClick={add} className="sm:w-fit">{busy ? "Đang thêm…" : "Thêm vòng"}</Button>
    </div>}
  </section>;
}
