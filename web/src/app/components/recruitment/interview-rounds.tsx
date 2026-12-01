"use client";

import { useState } from "react";
import { Button } from "@/app/components/ui/button";
import type { HrApplicationDetail } from "@/interface/hr-application";
import { getErrorMessage } from "@/services/api";
import { hrApplicationService } from "@/services/hr-application.service";
import { InterviewRoundCard } from "./interview-round-card";

export function InterviewRounds({ application, readOnly, onChanged }: { application: HrApplicationDetail; readOnly: boolean; onChanged: () => void }) {
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const canEdit = !readOnly && application.status === "INTERVIEW";
  async function add() {
    setBusy(true); setError("");
    try {
      await hrApplicationService.createRound(application.id, {
        name: name.trim(), interviewerEmail: email.trim(),
      });
      setName(""); setEmail(""); onChanged();
    } catch (reason) { setError(getErrorMessage(reason)); }
    finally { setBusy(false); }
  }
  return <section className="rounded-xl border bg-background p-5"><h2 className="text-lg font-semibold">Vòng phỏng vấn</h2>
    {application.rounds.length === 0 && <p className="mt-3 text-sm text-muted-foreground">Chưa có vòng phỏng vấn.</p>}
    <div className="mt-4 space-y-4">{application.rounds.map(round => <InterviewRoundCard key={round.id} applicationId={application.id} round={round} revisions={application.roundRevisions.filter(item => item.roundId === round.id)} canEdit={canEdit} onChanged={onChanged} />)}</div>
    {canEdit && <div className="mt-6 grid gap-3 border-t pt-5 sm:grid-cols-3"><h3 className="font-medium sm:col-span-3">Thêm vòng phỏng vấn</h3>
      <label className="text-sm">Tên vòng<input aria-label="Tên vòng" value={name} onChange={e => setName(e.target.value)} maxLength={200} className="mt-1 w-full rounded-lg border bg-background px-3 py-2" /></label>
      <label className="text-sm">Email người phỏng vấn<input aria-label="Email người phỏng vấn" type="email" value={email} onChange={e => setEmail(e.target.value)} className="mt-1 w-full rounded-lg border bg-background px-3 py-2" /></label>
      {error && <p role="alert" className="text-sm text-red-700 sm:col-span-3">{error}</p>}
      <Button disabled={busy || !name.trim() || !email.trim()} onClick={add} className="sm:w-fit">{busy ? "Đang thêm…" : "Thêm vòng"}</Button>
    </div>}
  </section>;
}
