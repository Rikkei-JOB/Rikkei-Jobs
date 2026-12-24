"use client";

import { Dialog } from "@base-ui/react/dialog";
import { useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useEffect, useRef, useState, type FormEvent, type RefObject } from "react";
import { FileCheck2, Send, BriefcaseBusiness, X } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import type { ApplicationDetail } from "@/interface/application";
import { applicationService } from "@/services/application.service";
import { ApplicationCvPicker } from "./application-cv-picker";
import { applicationCvsHref, rememberApplication, type ApplicationSource } from "./application-cv-return";
import { useAuthStore } from "@/hooks/use-auth-store";
import { ApiError, getErrorMessage } from "@/services/api";
import "./career.css";
import "./apply-dialog.css";

interface Props {
  jobId: string; open: boolean; onOpenChange(open: boolean): void; onApplied(application: ApplicationDetail): void;
  jobTitle?: string; companyName?: string; returnFocus?: RefObject<HTMLElement | null>;
  source: ApplicationSource;
  cvReturn?: { coverLetter: string; selectedCvId: string; createdCvId?: string } | null;
}
export function ApplyDialog(props: Props) {
  const token = useAuthStore(state => state.token);
  return <ApplyDialogSession key={`${token}:${props.jobId}:${props.cvReturn?.createdCvId ?? (props.cvReturn ? "draft" : "")}`} {...props} />;
}
function ApplyDialogSession({ jobId, open, onOpenChange, onApplied, jobTitle, companyName, returnFocus, source, cvReturn }: Props) {
  const [cvBusy, setCvBusy] = useState(false);
  const [token] = useState(() => useAuthStore.getState().token);
  const mounted = useRef(false);
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; }; }, []);
  const current = () => mounted.current && token === useAuthStore.getState().token;
  const [cvId, setCvId] = useState("");
  const [coverLetter, setCoverLetter] = useState(cvReturn?.coverLetter ?? "");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [uncertain, setUncertain] = useState(false);
  const submitting = useRef(false);
  const client = useQueryClient();

  function applied(application: ApplicationDetail) {
    void client.invalidateQueries({ queryKey: ["candidate-applications"] });
    onApplied(application);
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (submitting.current || cvBusy || !cvId || uncertain || !current()) return;
    submitting.current = true; setBusy(true); setError("");
    try {
      const result = await applicationService.apply(jobId, { cvId, coverLetter });
      if (current()) applied(result);
    } catch (err) {
      if (!current()) return;
      setError(getErrorMessage(err, "Không gửi được đơn. Vui lòng thử lại."));
      if (err instanceof ApiError && err.status === 0) setUncertain(true);
    } finally { submitting.current = false; if (current()) setBusy(false); }
  }
  async function reconcile() {
    if (submitting.current || !current()) return;
    submitting.current = true; setBusy(true);
    try {
      let page = 1;
      while (true) {
        const result = await applicationService.list({ page, size: 100 });
        if (!current()) return;
        const existing = result.items.find(a => a.jobId === jobId && a.status !== "REJECTED" && a.status !== "WITHDRAWN");
        if (existing) { const detail = await applicationService.detail(existing.id); if (current()) applied(detail); return; }
        if (page * 100 >= result.total) break;
        page++;
      }
      setUncertain(false); setError("Chưa thấy đơn đang xử lý cho vị trí này. Bạn có thể gửi lại.");
    } catch (err) { if (current()) setError(getErrorMessage(err)); }
    finally { submitting.current = false; setBusy(false); }
  }
  return <Dialog.Root open={open} onOpenChange={value => {
    if (busy || cvBusy) return;
    if (!value) setCvId("");
    onOpenChange(value);
  }}
    onOpenChangeComplete={value => {
      // Restore after the popup releases focus and the mobile action bar is visible.
      if (!value && returnFocus) requestAnimationFrame(() => returnFocus.current?.focus({ preventScroll: true }));
    }}>
    <Dialog.Portal>
      <Dialog.Backdrop className="career-dialog-backdrop" />
      <Dialog.Popup className="career career-dialog apply-dialog" finalFocus={returnFocus ? false : undefined}>
        <div className="career-dialog-heading">
          <div className="career-dialog-title-row">
            <div className="apply-heading-main"><span className="apply-heading-icon"><Send aria-hidden="true" /></span><div><Dialog.Title className="apply-heading-title">Nộp hồ sơ ứng tuyển</Dialog.Title>{jobTitle && <p className="apply-job-title"><BriefcaseBusiness aria-hidden="true" />{jobTitle}</p>}{companyName && <p className="apply-company-name">{companyName}</p>}</div></div>
            <Dialog.Close disabled={busy || cvBusy} aria-label="Đóng hộp ứng tuyển" className="career-dialog-close"><X /></Dialog.Close>
          </div>
          <Dialog.Description className="career-description">Chọn CV phù hợp và gửi lời giới thiệu đến nhà tuyển dụng.</Dialog.Description>
        </div>
        <form onSubmit={submit}>
          <div className="career-dialog-body">
          {open && <ApplicationCvPicker value={cvId} onChange={setCvId} disabled={busy || uncertain} onBusyChange={setCvBusy}
            initialSystemCvId={cvReturn?.createdCvId ?? cvReturn?.selectedCvId} systemCvsHref={applicationCvsHref(jobId)}
            onVisitSystemCvs={() => rememberApplication(jobId, source, coverLetter, cvId)} />}
          <div><label htmlFor="application-letter">Thư giới thiệu</label>
            <textarea id="application-letter" rows={5} maxLength={5000} value={coverLetter} onChange={e => setCoverLetter(e.target.value)} disabled={busy || cvBusy} aria-describedby="application-letter-help" placeholder="Giới thiệu ngắn về bạn và lý do phù hợp với vị trí…" />
            <p id="application-letter-help" className="career-field-help text-right">{coverLetter.length}/5.000 ký tự · Không bắt buộc</p>
          </div>
          <p className="career-snapshot-note"><FileCheck2 aria-hidden="true" /><span>CV sẽ được lưu thành bản PDF tại thời điểm nộp. Các chỉnh sửa CV sau đó không thay đổi bản đã gửi.</span></p>
          {error && <div role="alert" className="career-dialog-error"><p>{error}</p><Link href="/candidate/applications" className="career-text-link">Xem ứng tuyển của tôi</Link></div>}
          {uncertain && <div className="space-y-2"><p>Chưa xác định được kết quả gửi. Kiểm tra kết quả trước khi gửi lại.</p><Button className="career-secondary" type="button" variant="outline" disabled={busy || cvBusy} onClick={reconcile}>Kiểm tra kết quả</Button></div>}
          </div>
          <div className="career-dialog-footer">
            <Dialog.Close disabled={busy || cvBusy} className="career-secondary">Huỷ</Dialog.Close>
            <Button type="submit" disabled={busy || cvBusy || !cvId || uncertain} className="career-primary"><Send aria-hidden="true" />{busy ? "Đang xử lý…" : "Gửi ứng tuyển"}</Button>
          </div>
        </form>
      </Dialog.Popup>
    </Dialog.Portal>
  </Dialog.Root>;
}
