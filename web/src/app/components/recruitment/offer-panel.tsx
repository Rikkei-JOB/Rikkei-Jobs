"use client";

import { useState, useRef, useEffect, useId, type FormEvent } from "react";
import { Button } from "@/app/components/ui/button";
import type { HrApplicationDetail } from "@/interface/hr-application";
import { formatOfferSalary, offerStatusLabel } from "@/interface/offer";
import type { OfferLocation } from "@/interface/offer";
import { ApiError, getErrorMessage } from "@/services/api";
import { hrApplicationService } from "@/services/hr-application.service";
import { useJourneyNow } from "@/app/components/applications/use-journey-now";
import { interviewResultBlockedReason } from "@/app/components/interviews/interview-result-eligibility";
import { offerDateError, vietnamDate, vietnamDeadline } from "@/config/offer-validation";

export function OfferPanel({
  application,
  onChanged,
  readOnly = false,
  onBusyChange,
}: {
  application: HrApplicationDetail;
  onChanged: () => void;
  readOnly?: boolean;
  onBusyChange?(busy: boolean): void;
}) {
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(false);
  const [revoking, setRevoking] = useState(false);
  const [revokeReason, setRevokeReason] = useState("");
  const startAt = application.offer ? `${application.offer.startDate}T00:00:00+07:00` : undefined;
  const now = useJourneyNow([...(startAt ? [startAt] : []), ...(application.offer ? [application.offer.responseDeadline] : [])]);
  const saving = useRef(false);
  const unknownOutcome = useRef(false);
  const [uncertain, setUncertain] = useState(false);
  async function reconcile() {
    if (saving.current || busy) return;
    saving.current = true;
    setBusy(true);
    onBusyChange?.(true);
    try {
      const current = await hrApplicationService.detail(application.id);
      setSent(Boolean(current.offer && current.offer.status !== "REVOKED"));
      setLocallyConfirmedAt(current.onboardConfirmedAt ?? null);
      unknownOutcome.current = false;
      setUncertain(false);
      setError("Đã kiểm tra lại kết quả trên máy chủ.");
      onChanged();
    } catch (reason) {
      setError(getErrorMessage(reason));
    } finally {
      saving.current = false;
      setBusy(false);
      onBusyChange?.(unknownOutcome.current);
    }
  }
  const [error, setError] = useState("");
  const [position, setPosition] = useState(application.jobTitle);
  const [salary, setSalary] = useState("");
  const [startDate, setStartDate] = useState("");
  const branchPickerId = useId();
  const locationHelpId = useId();
  const reselectBranchFor = useRef<string | null>(null);
  const [location, setLocation] = useState<{ key: string; data?: OfferLocation; selectedId?: string; error?: string } | null>(null);
  const [locationAttempt, setLocationAttempt] = useState(0);
  const [responseDeadline, setResponseDeadline] = useState("");
  const [note, setNote] = useState("");
  const [locallyConfirmedAt, setLocallyConfirmedAt] = useState<string | null>(
    null,
  );
  const rounds = [...application.rounds].sort((a, b) => a.roundNo - b.roundNo);
  const eligible =
    application.status === "INTERVIEW" &&
    rounds.length > 0 &&
    !rounds.some((round) => round.result === "PENDING" || round.result === "NO_SHOW" || interviewResultBlockedReason(round, now)) &&
    rounds[rounds.length - 1].result === "PASS";
  const canCreate = eligible && !readOnly && (!application.offer || application.offer.status === "REVOKED");

  const offerScope = [application.id, application.offer?.id ?? "new"].join(":");
  const locationKey = [offerScope, canCreate, locationAttempt].join(":");
  useEffect(() => {
    if (!canCreate) return;
    const controller = new AbortController();
    let active = true;
    hrApplicationService.offerLocation(application.id, controller.signal).then(data => {
      if (!active) return;
      const selectedId = reselectBranchFor.current !== offerScope
        && data.branches.some(branch => branch.id === data.defaultBranchId)
        ? data.defaultBranchId ?? ""
        : "";
      setLocation({ key: locationKey, data, selectedId });
    }).catch(reason => {
      if (active) setLocation({ key: locationKey, error: getErrorMessage(reason) });
    });
    return () => { active = false; controller.abort(); };
  }, [application.id, canCreate, locationKey, offerScope]);

  const currentLocation = location?.key === locationKey ? location : null;
  const branches = currentLocation?.data?.branches ?? [];
  const selectedBranch = branches.find(branch => branch.id === currentLocation?.selectedId);
  function reloadLocation() {
    setLocation(null);
    setLocationAttempt(value => value + 1);
  }

  async function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const amount = Number(salary.replaceAll(".", ""));
    if (!Number.isSafeInteger(amount) || amount <= 0) {
      setError("Lương phải là số nguyên VND lớn hơn 0.");
      return;
    }
    const dateError = offerDateError(startDate, vietnamDeadline(responseDeadline), Date.now());
    if (dateError) {
      setError(dateError);
      return;
    }
    if (saving.current || busy || !canCreate || !selectedBranch || uncertain || sent) return;
    saving.current = true;
    setBusy(true);
    onBusyChange?.(true);
    setError("");
    try {
      await hrApplicationService.sendOffer(application.id, {
        position: position.trim(),
        salary: amount,
        startDate,
        branchId: selectedBranch.id,
        responseDeadline: new Date(vietnamDeadline(responseDeadline)).toISOString(),
        note: note.trim() || null,
      });
      setSent(true);
      onChanged();
    } catch (reason) {
      setError(getErrorMessage(reason));
      if (reason instanceof ApiError && reason.status === 409) {
        reselectBranchFor.current = offerScope;
        onChanged();
        reloadLocation();
      }
      if (reason instanceof ApiError && reason.status === 0) {
        unknownOutcome.current = true;
        setUncertain(true);
        setError("Chưa rõ kết quả. Kiểm tra lại trạng thái trước khi gửi lại.");
      }
    } finally {
      saving.current = false;
      setBusy(false);
      onBusyChange?.(unknownOutcome.current);
    }
  }

  async function confirmOnboard() {
    if (saving.current || busy || readOnly || uncertain) return;
    if (application.offer && vietnamDate(Date.now()) < application.offer.startDate) return;
    saving.current = true;
    setBusy(true);
    onBusyChange?.(true);
    setError("");
    try {
      const record = await hrApplicationService.confirmOnboard(application.id);
      setLocallyConfirmedAt(record.confirmedAt);
      onChanged();
    } catch (reason) {
      setError(getErrorMessage(reason));
      if (reason instanceof ApiError && reason.status === 409) onChanged();
      if (reason instanceof ApiError && reason.status === 0) {
        unknownOutcome.current = true;
        setUncertain(true);
        setError("Chưa rõ kết quả. Kiểm tra lại trạng thái trước khi gửi lại.");
      }
    } finally {
      saving.current = false;
      setBusy(false);
      onBusyChange?.(unknownOutcome.current);
    }
  }

  async function revoke(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving.current || busy || readOnly || uncertain || !application.offer || !revokeReason.trim()) return;
    saving.current = true; setBusy(true); onBusyChange?.(true); setError("");
    try {
      await hrApplicationService.revokeOffer(application.id, application.offer.id, revokeReason.trim());
      setRevoking(false); onChanged();
    } catch (reason) {
      setError(getErrorMessage(reason));
      if (reason instanceof ApiError && reason.status === 409) onChanged();
      if (reason instanceof ApiError && reason.status === 0) {
        unknownOutcome.current = true; setUncertain(true);
        setError("Chưa rõ kết quả. Kiểm tra lại trạng thái trước khi thao tác tiếp.");
      }
    } finally { saving.current = false; setBusy(false); onBusyChange?.(unknownOutcome.current); }
  }

  if ((!eligible || readOnly) && !application.offer)
    return (
      <section className="rounded-xl border bg-background p-5">
        <h2 className="text-lg font-semibold">Chưa có offer</h2>
        <p className="mt-2 text-sm text-muted-foreground">
          Có thể gửi offer khi hồ sơ ở bước phỏng vấn, tất cả vòng đã có kết quả
          và vòng cuối đạt; mọi vòng phải có lịch xác nhận đã kết thúc, không có vòng Không tham dự.
        </p>
      </section>
    );
  const confirmedAt = application.onboardConfirmedAt ?? locallyConfirmedAt;
  return (
    <section className="rounded-xl border bg-background p-5">
      <h2 className="text-lg font-semibold">Offer</h2>
      {error && (
        <p role="alert" className="mt-3 text-sm text-destructive">
          {error}
        </p>
      )}
      {uncertain && (
        <Button variant="outline" disabled={busy} onClick={reconcile}>
          Kiểm tra kết quả
        </Button>
      )}
      {application.offer && (
        <div className="mt-4 space-y-2 text-sm">
          <p>
            <strong>Trạng thái:</strong>{" "}
            {offerStatusLabel[application.offer.status]}
          </p>
          <p><strong>Phiên bản:</strong> {application.offer.version ?? 1}</p>
          {application.offer.revokeReason && <p><strong>Lý do thu hồi:</strong> {application.offer.revokeReason}</p>}
          <p>
            <strong>Vị trí:</strong> {application.offer.position}
          </p>
          <p>
            <strong>Lương:</strong>{" "}
            {formatOfferSalary(application.offer.salary)}
          </p>
          <p>
            <strong>Ngày bắt đầu:</strong> {application.offer.startDate}
          </p>
          <p>
            <strong>Địa điểm:</strong> {application.offer.workLocation}
          </p>
          <p>
            <strong>Hạn trả lời:</strong>{" "}
            {new Date(application.offer.responseDeadline).toLocaleString(
              "vi-VN", { timeZone: "Asia/Ho_Chi_Minh" },
            )}
          </p>
          {application.offer.respondedAt && (
            <p>
              <strong>Đã phản hồi:</strong>{" "}
              {new Date(application.offer.respondedAt).toLocaleString("vi-VN")}
            </p>
          )}
          {application.offer.note && (
            <p>
              <strong>Ghi chú:</strong> {application.offer.note}
            </p>
          )}
          {application.offer.declineReason && (
            <p>
              <strong>Lý do từ chối:</strong> {application.offer.declineReason}
            </p>
          )}
          {application.offer.status === "ACCEPTED" &&
            application.status === "HIRED" &&
            (confirmedAt ? (
              <p>
                <strong>Đã xác nhận đi làm:</strong>{" "}
                {new Date(confirmedAt).toLocaleString("vi-VN")}
              </p>
            ) : (
              !readOnly && (
                <Button disabled={busy || uncertain || vietnamDate(now) < application.offer.startDate} onClick={confirmOnboard}>
                  Xác nhận đã đi làm
                </Button>
              )
            ))}
          {application.offer.status === "ACCEPTED" && !confirmedAt && vietnamDate(now) < application.offer.startDate && <p className="text-muted-foreground">Có thể xác nhận đi làm từ ngày {application.offer.startDate} (giờ Việt Nam).</p>}
          {!readOnly && application.status === "OFFER" && application.offer.status === "SENT" && Date.parse(application.offer.responseDeadline) > now && (
            revoking ? <form onSubmit={revoke} className="space-y-3 rounded-lg border p-4">
              <p>Thu hồi sẽ khóa phản hồi offer này và đưa hồ sơ về bước Phỏng vấn. Nội dung bản cũ được giữ lại.</p>
              <label className="block">Lý do thu hồi<textarea aria-label="Lý do thu hồi" required maxLength={1000} disabled={busy || uncertain} value={revokeReason} onChange={event => setRevokeReason(event.target.value)} rows={3} className="mt-2 w-full rounded-lg border border-input bg-background px-3 py-2 text-base sm:text-sm" /></label>
              <p className="text-xs text-muted-foreground">Lý do này được hiển thị cho ứng viên.</p>
              <div className="flex flex-wrap gap-2"><Button type="button" variant="outline" disabled={busy || uncertain} onClick={() => setRevoking(false)}>Huỷ thu hồi</Button><Button type="submit" disabled={busy || uncertain || !revokeReason.trim()}>Xác nhận thu hồi</Button></div>
            </form> : <Button variant="outline" disabled={busy || uncertain} onClick={() => setRevoking(true)}>Thu hồi offer</Button>
          )}
        </div>
      )}
      {canCreate && <>
        {application.offer?.status === "REVOKED" && <h3 className="mt-6 font-semibold">Phát hành lại offer</h3>}
        <form onSubmit={send}>
          <fieldset
            disabled={busy || uncertain || sent}
            className="mt-4 grid gap-4 sm:grid-cols-2"
          >
            <label className="block text-sm">
              Vị trí offer
              <input
                className="mt-1 w-full rounded-lg border bg-background px-3 py-2"
                required
                maxLength={255}
                value={position}
                onChange={(e) => setPosition(e.target.value)}
              />
            </label>
            <label className="block text-sm">
              Lương gross/tháng (VND)
              <input
                className="mt-1 w-full rounded-lg border bg-background px-3 py-2"
                type="text"
                inputMode="numeric"
                required
                value={salary}
                onChange={(e) => {
                  const digits = e.target.value.replace(/[.,\s]/g, "");
                  if (/^\d{0,18}$/.test(digits))
                    setSalary(digits.replace(/\B(?=(\d{3})+(?!\d))/g, "."));
                }}
              />
            </label>
            <label className="block text-sm">
              Ngày bắt đầu
              <input
                className="mt-1 w-full rounded-lg border bg-background px-3 py-2"
                type="date"
                min={vietnamDate(now)}
                required
                value={startDate}
                onChange={(e) => setStartDate(e.target.value)}
              />
            </label>
            <div className="min-w-0 space-y-2">
              <label htmlFor={branchPickerId} className="block text-sm font-medium">Chi nhánh làm việc</label>
              <select
                id={branchPickerId}
                aria-describedby={locationHelpId}
                className="min-h-11 w-full rounded-lg border border-input bg-background px-3 py-2 text-base focus-visible:outline-2 focus-visible:outline-ring sm:text-sm"
                required
                disabled={!branches.length}
                value={selectedBranch?.id ?? ""}
                onChange={event => {
                  const selectedId = event.target.value;
                  setLocation(current => current?.key === locationKey ? { ...current, selectedId } : current);
                }}
              >
                <option value="">Chọn chi nhánh</option>
                {branches.map(branch => <option key={branch.id} value={branch.id}>
                  {branch.name} — {branch.address}, {branch.city}
                </option>)}
              </select>
              <div id={locationHelpId} className="text-sm text-muted-foreground" aria-live="polite">
                {!currentLocation && "Đang tải danh sách chi nhánh…"}
                {currentLocation?.data?.blockedReason}
                {currentLocation?.error && <>
                  <p role="alert">{currentLocation.error}</p>
                  <Button type="button" variant="outline" onClick={reloadLocation}>Thử lại địa điểm</Button>
                </>}
              </div>
            </div>
            <label className="block text-sm">
              Hạn trả lời
              <input
                className="mt-1 w-full rounded-lg border bg-background px-3 py-2"
                type="datetime-local"
                aria-label="Hạn trả lời"
                required
                value={responseDeadline}
                onChange={(e) => setResponseDeadline(e.target.value)}
              />
              <span className="mt-1 block text-xs text-muted-foreground">Giờ Việt Nam (UTC+7)</span>
            </label>
            <label className="block text-sm">
              Ghi chú
              <textarea
                className="mt-1 w-full rounded-lg border bg-background px-3 py-2"
                maxLength={2000}
                value={note}
                onChange={(e) => setNote(e.target.value)}
              />
            </label>
            <div className="sm:col-span-2">
              <Button type="submit" disabled={busy || !selectedBranch}>
                {busy ? "Đang gửi…" : application.offer?.status === "REVOKED" ? "Phát hành lại offer" : "Gửi offer"}
              </Button>
            </div>
          </fieldset>
        </form>
      </>}
      {application.offer?.status === "REVOKED" && !eligible && <p className="mt-4 text-sm text-muted-foreground">Chưa thể phát hành lại: mọi vòng cần có kết quả và lịch xác nhận đã kết thúc, không có vòng Không tham dự, vòng cuối phải Đạt.</p>}
      {(application.offerHistory?.length ?? 0) > 1 && <div className="mt-6 space-y-3 border-t pt-4"><h3 className="font-semibold">Lịch sử phiên bản offer</h3>
        {application.offerHistory?.filter(item => item.id !== application.offer?.id).map(item => <details key={item.id} className="rounded-lg border p-3"><summary className="cursor-pointer font-medium">Phiên bản {item.version ?? 1} · {offerStatusLabel[item.status]}</summary><div className="mt-3 space-y-2 text-sm"><p>{item.position} · {formatOfferSalary(item.salary)}</p><p>Ngày bắt đầu: {item.startDate} · {item.workLocation}</p><p>Hạn trả lời: {new Date(item.responseDeadline).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}</p>{item.note && <p className="whitespace-pre-wrap">{item.note}</p>}{item.revokeReason && <p>Lý do thu hồi: {item.revokeReason}</p>}{item.revokedAt && <p>Thu hồi: {new Date(item.revokedAt).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })} · {item.revokedBy}</p>}</div></details>)}
      </div>}
    </section>
  );
}
