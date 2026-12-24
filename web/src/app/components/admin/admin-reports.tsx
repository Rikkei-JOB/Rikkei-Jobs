"use client";

import { useState, type FormEvent } from "react";
import { AlertCircle, CheckCircle2, ChevronLeft, ChevronRight, FileWarning, Inbox, UserRound } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { useDataReports, useResolveReport, useUpdateEvidence } from "@/hooks/use-admin";
import type { AdminEvidence, DataReport, DataReportStatus } from "@/interface/admin";
import { REPORT_STATUS_LABEL, ReportStatusBadge, errorText, fieldError, formatDateTime } from "./admin-format";
import "./admin.css";

const PAGE_SIZE = 10;
const TABS: { value: DataReportStatus | ""; label: string }[] = [
  { value: "OPEN", label: REPORT_STATUS_LABEL.OPEN },
  { value: "RESOLVED", label: REPORT_STATUS_LABEL.RESOLVED },
  { value: "REJECTED", label: REPORT_STATUS_LABEL.REJECTED },
  { value: "", label: "Tất cả" },
];

/** Báo dữ liệu sai (NT-12): ứng viên báo bằng chứng sai; ADMIN sửa bằng chứng (bắt buộc lý do) rồi đóng báo cáo kèm kết quả. */
export function AdminReports() {
  const [status, setStatus] = useState<DataReportStatus | "">("OPEN");
  const [page, setPage] = useState(1);
  const reports = useDataReports(status || undefined, page, PAGE_SIZE);
  const pages = reports.data ? Math.max(1, Math.ceil(reports.data.total / PAGE_SIZE)) : 1;

  return <div className="adm">
    <TaskBanner eyebrow="Dữ liệu" title="Báo dữ liệu sai" illustration="applications" compact
      description="Ứng viên báo bằng chứng kỹ năng chưa đúng. Sửa bằng chứng nếu cần rồi đóng báo cáo; ứng viên thấy kết quả ngay trong hồ sơ." />

    <div className="adm-tabs" role="tablist" aria-label="Lọc theo trạng thái">
      {TABS.map(tab => <button key={tab.value || "all"} type="button" role="tab" className="adm-tab" aria-selected={status === tab.value}
        onClick={() => { setStatus(tab.value); setPage(1); }}>{tab.label}{status === tab.value && reports.data ? <span>{reports.data.total}</span> : null}</button>)}
    </div>

    {reports.error ? <div role="alert" className="adm-panel adm-panel-body"><p>{errorText(reports.error)}</p><Button variant="outline" className="mt-3" onClick={() => reports.refetch()}>Thử lại</Button></div>
      : reports.isPending ? <div className="h-64 rounded-xl bg-[var(--surface-border)] motion-safe:animate-pulse" role="status" aria-label="Đang tải" />
      : reports.data.items.length === 0 ? <p className="adm-empty flex-wrap adm-panel px-5"><Inbox aria-hidden="true" />{status === "OPEN" ? "Không có báo cáo nào đang chờ xử lý." : "Không có báo cáo."}{" "}
          {status ? <Button variant="link" onClick={() => { setStatus(""); setPage(1); }}>Xem tất cả</Button>
          : <Button variant="link" onClick={() => void reports.refetch()}>Làm mới</Button>}
        </p>
      : <ul className="adm-reports" aria-busy={reports.isFetching}>{reports.data.items.map(report => <ReportCard key={report.id} report={report} />)}</ul>}

    {pages > 1 && <div className="adm-pager">
      <span>Trang {page}/{pages} · {reports.data?.total ?? 0} báo cáo</span>
      <div className="flex gap-2">
        <button type="button" className="adm-btn" disabled={page <= 1} onClick={() => setPage(page - 1)}><ChevronLeft aria-hidden="true" />Trước</button>
        <button type="button" className="adm-btn" disabled={page >= pages} onClick={() => setPage(page + 1)}>Sau<ChevronRight aria-hidden="true" /></button>
      </div>
    </div>}
  </div>;
}

function ReportCard({ report }: { report: DataReport }) {
  return <li className="adm-panel" aria-label={`Báo cáo của ${report.candidateName ?? report.userId}`}>
    <div className="adm-panel-head">
      <div className="adm-person">
        <span className="adm-avatar" style={{ background: "var(--brand-soft)", color: "var(--brand)" }}><UserRound className="size-4" aria-hidden="true" /></span>
        <span><strong>{report.candidateName ?? report.userId}</strong><small>{report.candidateEmail} · gửi {formatDateTime(report.createdAt)}</small></span>
      </div>
      <ReportStatusBadge status={report.status} />
    </div>
    <div className="adm-panel-body grid gap-3">
      <p className="text-sm">
        <span className="adm-muted">Bằng chứng: </span><strong className="text-[var(--heading)]">{report.evidenceTitle}</strong> · {report.skillName}
        {report.evidence ? <span className="adm-muted"> · hiện tại &quot;{report.evidence.title}&quot;, {report.evidence.score}/100</span>
          : report.evidenceId === null ? <span className="adm-muted"> · bằng chứng đã bị xoá khi đồng bộ</span> : null}
      </p>
      <blockquote className="adm-report-quote">{report.content}</blockquote>
      {report.status === "OPEN" ? <div className="adm-report-grid">
        {report.evidence ? <EvidenceEditForm evidence={report.evidence} /> : null}
        <ResolveForm report={report} />
      </div> : <p className="adm-note" data-tone={report.status === "RESOLVED" ? "success" : undefined}>
        <CheckCircle2 aria-hidden="true" /><span><strong>Kết quả ({formatDateTime(report.resolvedAt)}):</strong> {report.resolution}</span></p>}
    </div>
  </li>;
}

function EvidenceEditForm({ evidence }: { evidence: AdminEvidence }) {
  const update = useUpdateEvidence();
  const [title, setTitle] = useState(evidence.title);
  const [score, setScore] = useState(String(evidence.score));
  const [reason, setReason] = useState("");
  const [saved, setSaved] = useState(false);
  const id = evidence.id;
  const reasonError = fieldError(update.error, "reason");

  function submit(event: FormEvent) {
    event.preventDefault();
    setSaved(false);
    const nextScore = Number(score);
    update.mutate({ id, payload: {
      title: title.trim() !== evidence.title ? title.trim() : undefined,
      score: nextScore !== Number(evidence.score) ? nextScore : undefined,
      reason: reason.trim(),
    } }, { onSuccess: () => { setSaved(true); setReason(""); } });
  }

  return <form className="adm-subpanel" onSubmit={submit}>
    <h3>Sửa bằng chứng</h3>
    {evidence.fromExternalRecord && <p className="adm-hint">Bằng chứng từ nguồn ngoài: sửa ở bản ghi gốc, giữ qua các lần đồng bộ và áp cho mọi kỹ năng ánh xạ từ bản ghi đó.</p>}
    <div className="adm-fields" data-cols="2">
      <label className="adm-label" htmlFor={`ev-title-${id}`}>Tên
        <input id={`ev-title-${id}`} className="adm-input" value={title} maxLength={255} onChange={event => setTitle(event.target.value)} />
        {fieldError(update.error, "title") && <span className="adm-field-error">{fieldError(update.error, "title")}</span>}</label>
      <label className="adm-label" htmlFor={`ev-score-${id}`}>Điểm (0–100)
        <input id={`ev-score-${id}`} className="adm-input" type="number" min={0} max={100} step="0.01" value={score} onChange={event => setScore(event.target.value)} />
        {fieldError(update.error, "score") && <span className="adm-field-error">{fieldError(update.error, "score")}</span>}</label>
    </div>
    <label className="adm-label" htmlFor={`ev-reason-${id}`}>Lý do sửa <span className="adm-hint">(bắt buộc)</span>
      <input id={`ev-reason-${id}`} className="adm-input" value={reason} maxLength={500} aria-invalid={Boolean(reasonError) || undefined}
        aria-describedby={reasonError ? `ev-reason-${id}-error` : undefined} onChange={event => setReason(event.target.value)} />
      {reasonError && <span id={`ev-reason-${id}-error`} className="adm-field-error">{reasonError}</span>}</label>
    {update.error && !reasonError && !fieldError(update.error, "score") && !fieldError(update.error, "title")
      && <p role="alert" className="adm-error">{errorText(update.error)}</p>}
    {saved && <p role="status" className="adm-note" data-tone="success"><CheckCircle2 aria-hidden="true" />Đã sửa bằng chứng, điểm kỹ năng đã tính lại.</p>}
    <div className="adm-form-actions"><button type="submit" className="adm-btn" disabled={update.isPending}>{update.isPending ? "Đang lưu…" : "Lưu bằng chứng"}</button></div>
  </form>;
}

function ResolveForm({ report }: { report: DataReport }) {
  const resolve = useResolveReport();
  const [status, setStatus] = useState<"RESOLVED" | "REJECTED">("RESOLVED");
  const [resolution, setResolution] = useState("");
  const id = `resolution-${report.id}`;

  function submit(event: FormEvent) {
    event.preventDefault();
    resolve.mutate({ id: report.id, status, resolution: resolution.trim() });
  }

  return <form className="adm-subpanel" onSubmit={submit}>
    <h3>Xử lý báo cáo</h3>
    <div className="adm-segment" role="group" aria-label="Kết luận">
      {(["RESOLVED", "REJECTED"] as const).map(value => <button key={value} type="button" aria-pressed={status === value} onClick={() => setStatus(value)}>
        {value === "RESOLVED" ? "Đã xử lý" : "Từ chối"}</button>)}
    </div>
    <label className="adm-label" htmlFor={id}>Kết quả gửi ứng viên
      <textarea id={id} className="adm-input" rows={3} maxLength={2000} required value={resolution} onChange={event => setResolution(event.target.value)}
        placeholder={status === "RESOLVED" ? "VD: Đã sửa điểm thành 90 theo kết quả phúc khảo." : "VD: Điểm khớp với bảng điểm gốc của LMS nên giữ nguyên."} /></label>
    {resolve.error && <p role="alert" className="adm-error flex items-center gap-1.5"><AlertCircle className="size-4" aria-hidden="true" />{errorText(resolve.error)}</p>}
    <div className="adm-form-actions"><button type="submit" className="adm-btn" data-tone="primary" disabled={resolve.isPending || !resolution.trim()}>
      <FileWarning aria-hidden="true" />{resolve.isPending ? "Đang lưu…" : "Đóng báo cáo"}</button></div>
  </form>;
}
