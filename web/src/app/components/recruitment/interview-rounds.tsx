"use client";

import { useId, useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Button } from "@/app/components/ui/button";
import { Input } from "@/app/components/ui/input";
import { useAuthStore } from "@/hooks/use-auth-store";
import type { HrApplicationDetail } from "@/interface/hr-application";
import { ApiError, getErrorMessage } from "@/services/api";
import { companyInterviewerService } from "@/services/company-interviewer.service";
import { hrApplicationService } from "@/services/hr-application.service";
import { InterviewRoundCard } from "./interview-round-card";

export function InterviewRounds({ application, readOnly, onChanged, onBusyChange }: { application: HrApplicationDetail; readOnly: boolean; onChanged: () => void; onBusyChange?(busy: boolean): void }) {
  const [name, setName] = useState("");
  const [search, setSearch] = useState("");
  const [selection, setSelection] = useState<{ scope: string; id: string } | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [uncertain, setUncertain] = useState(false);
  const [roundBusy, setRoundBusy] = useState(false);
  const saving = useRef(false);
  const draftAttempt = useRef<{ scope: string; name: string; interviewerId: string; roundId: string } | null>(null);
  const pending = useRef<string | null>(null);
  const canEdit = !readOnly && application.status === "INTERVIEW";
  const userId = useAuthStore(state => state.user?.id);
  const pickerId = useId();
  const rosterHint = useId();
  const scope = [userId, application.id].join(":");
  const roster = useQuery({
    queryKey: ["company-interviewers", userId, application.id],
    queryFn: ({ signal }) => companyInterviewerService.list(signal),
    enabled: canEdit && Boolean(userId),
    retry: false,
  });
  const rosterReady = roster.isSuccess && !roster.isFetching;
  const rosterItems = rosterReady ? roster.data : [];
  const selected = selection?.scope === scope ? rosterItems.find(hr => hr.id === selection.id) : undefined;
  const searchText = search.trim().toLocaleLowerCase("vi");
  const options = rosterItems
    .filter(hr => hr.id === selected?.id || hr.email.toLowerCase().includes(searchText)
      || hr.fullName?.toLocaleLowerCase("vi").includes(searchText))
    .sort((first, second) => Number(second.id === userId) - Number(first.id === userId));
  const pickerDisabled = busy || uncertain || roundBusy || !rosterReady || !rosterItems.length;
  async function reconcile() {
    if (saving.current || !pending.current) return;
    saving.current = true; setBusy(true);
    try {
      const current = await hrApplicationService.detail(application.id);
      const created = current.rounds.some(round => round.id === pending.current);
      pending.current = null;
      setUncertain(false);
      if (created) {
        draftAttempt.current = null;
        setName(""); setSelection(null); setSearch(""); setError(""); onChanged();
      } else if (current.status === "INTERVIEW") {
        setError("Máy chủ chưa lưu vòng này. Bạn có thể gửi lại bản nháp.");
      } else {
        setError("Đơn không còn ở bước phỏng vấn.");
        onChanged();
      }
    } catch (reason) { setError(getErrorMessage(reason)); }
    finally { saving.current = false; setBusy(false); onBusyChange?.(Boolean(pending.current)); }
  }
  async function add() {
    if (!canEdit || !selected || !name.trim() || saving.current || pending.current || roundBusy) return;
    const previous = draftAttempt.current;
    const roundName = name.trim();
    const roundId = previous?.scope === scope && previous.name === roundName && previous.interviewerId === selected.id
      ? previous.roundId : crypto.randomUUID();
    draftAttempt.current = { scope, name: roundName, interviewerId: selected.id, roundId };
    saving.current = true;
    pending.current = roundId;
    setBusy(true); onBusyChange?.(true); setError("");
    try {
      await hrApplicationService.createRound(application.id, {
        name: roundName, interviewerId: selected.id, roundId,
      });
      draftAttempt.current = null;
      pending.current = null; setName(""); setSelection(null); setSearch(""); onChanged();
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 0) {
        setUncertain(true); setError("Chưa rõ kết quả. Kiểm tra lại kết quả trước khi gửi lại.");
      } else {
        pending.current = null;
        setError(getErrorMessage(reason));
        if (reason instanceof ApiError && reason.status === 409) {
          setSelection(null);
          void roster.refetch();
        }
      }
    }
    finally { saving.current = false; setBusy(false); onBusyChange?.(Boolean(pending.current)); }
  }
  return <section className="rounded-xl border bg-background p-5"><h2 className="text-lg font-semibold">Vòng phỏng vấn</h2>
    {application.rounds.length === 0 && <p className="mt-3 text-sm text-muted-foreground">Chưa có vòng phỏng vấn.</p>}
    <div className="mt-4 space-y-4">{application.rounds.map(round => <InterviewRoundCard key={round.id} applicationId={application.id} round={round} revisions={application.roundRevisions.filter(item => item.roundId === round.id)} canEdit={canEdit && !busy && !uncertain} onBusyChange={value => { setRoundBusy(value); onBusyChange?.(value); }} onChanged={onChanged} />)}</div>
    {canEdit && <div className="mt-6 grid gap-3 border-t pt-5 sm:grid-cols-3"><h3 className="font-medium sm:col-span-3">Thêm vòng phỏng vấn</h3>
      <label className="text-sm">Tên vòng<input aria-label="Tên vòng" disabled={busy || uncertain || roundBusy} value={name} onChange={e => setName(e.target.value)} maxLength={200} className="mt-1 w-full rounded-lg border bg-background px-3 py-2" /></label>
      <div className="space-y-2 sm:col-span-2">
        <label className="block text-sm font-medium">Tìm HR
          <Input type="search" value={search} onChange={event => setSearch(event.target.value)}
            placeholder="Tên hoặc email" disabled={pickerDisabled} className="mt-2 min-h-11" />
        </label>
        <label htmlFor={pickerId} className="block text-sm font-medium">Người phỏng vấn</label>
          <select id={pickerId} value={selected?.id ?? ""} disabled={pickerDisabled} aria-describedby={rosterHint}
            onChange={event => setSelection({ scope, id: event.target.value })}
            className="mt-2 min-h-11 w-full rounded-lg border border-input bg-background px-3 py-2 text-base focus-visible:outline-2 focus-visible:outline-ring sm:text-sm">
            <option value="">Chọn HR</option>
            {options.map(hr => <option key={hr.id} value={hr.id}>
              {[hr.id === userId ? "Tôi" : null, hr.fullName, hr.email].filter(Boolean).join(" · ")}
            </option>)}
          </select>
        <div id={rosterHint} className="text-sm text-muted-foreground" aria-live="polite">
          {roster.isFetching && "Đang tải danh sách HR…"}
          {roster.isError && !roster.isFetching && <p role="alert">{getErrorMessage(roster.error)}</p>}
          {rosterReady && !rosterItems.length && "Không có HR đang hoạt động để chọn."}
          {rosterReady && rosterItems.length > 0 && !options.length && "Không tìm thấy HR phù hợp."}
        </div>
        {(roster.isError || (rosterReady && !rosterItems.length)) &&
          <Button type="button" variant="outline" disabled={busy || uncertain || roundBusy || roster.isFetching}
            onClick={() => void roster.refetch()}>Thử lại danh sách HR</Button>}
      </div>
      {error && <p role="alert" className="text-sm text-red-700 sm:col-span-3">{error}</p>}
      {uncertain && <Button variant="outline" disabled={busy} onClick={reconcile}>Kiểm tra lại kết quả</Button>}
      <Button disabled={busy || uncertain || roundBusy || !name.trim() || !selected} onClick={add} className="sm:w-fit">{busy ? "Đang thêm…" : "Thêm vòng"}</Button>
    </div>}
  </section>;
}
