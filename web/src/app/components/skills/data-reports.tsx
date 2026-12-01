"use client";

import * as React from "react";
import { Flag } from "lucide-react";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { Card, CardContent, CardHeader } from "@/app/components/ui/card";
import { REPORT_STATUS_LABEL, errorText, formatDateTime } from "@/app/components/admin/admin-format";
import { BADGE, META, SECONDARY_CTA, SECTION_TITLE, TONE } from "@/app/components/profile/display";
import { useCreateDataReport, useMyDataReports } from "@/hooks/use-admin";
import type { DataReport, DataReportStatus } from "@/interface/admin";

const STATUS_TONE: Record<DataReportStatus, string> = { OPEN: TONE.warning, RESOLVED: TONE.success, REJECTED: TONE.neutral };

function StatusBadge({ status }: { status: DataReportStatus }) {
  return <span className={`${BADGE} ${STATUS_TONE[status]}`}>{REPORT_STATUS_LABEL[status]}</span>;
}

/** Báo cáo gần nhất của mỗi bằng chứng (danh sách đã sắp mới nhất trước). */
export type ReportsByEvidence = Map<string, DataReport>;

export function useReportsByEvidence(enabled: boolean): ReportsByEvidence | null {
  const { data } = useMyDataReports(enabled);
  return React.useMemo(() => {
    if (!enabled) return null;
    const map: ReportsByEvidence = new Map();
    for (const report of data ?? []) {
      if (report.evidenceId && !map.has(report.evidenceId)) map.set(report.evidenceId, report);
    }
    return map;
  }, [data, enabled]);
}

/** Nút "Báo dữ liệu sai" dưới một bằng chứng (NT-12); đã báo thì hiện trạng thái và kết quả xử lý. */
export function EvidenceReport({ evidenceId, reports }: { evidenceId: string; reports: ReportsByEvidence }) {
  const latest = reports.get(evidenceId);
  const create = useCreateDataReport();
  const [open, setOpen] = React.useState(false);
  const [content, setContent] = React.useState("");
  const id = `report-${evidenceId}`;

  if (latest?.status === "OPEN") {
    return <p className={`mt-2 flex flex-wrap items-center gap-1.5 ${META}`}>
      <StatusBadge status="OPEN" /> Đã báo sai lúc {formatDateTime(latest.createdAt)}, đang chờ quản trị xử lý.
    </p>;
  }

  function submit(e: React.FormEvent) {
    e.preventDefault();
    create.mutate({ evidenceId, content: content.trim() }, { onSuccess: () => { setOpen(false); setContent(""); } });
  }

  return <div className="mt-2 space-y-2">
    {latest ? <p className="flex flex-wrap items-center gap-1.5 text-xs text-[#334155]">
      <StatusBadge status={latest.status} /><span className="text-[#64748B]">Kết quả:</span>{latest.resolution}
    </p> : null}
    {open ? <form onSubmit={submit} className="space-y-2">
      <label htmlFor={id} className="block text-xs font-medium text-[#051A53]">Dữ liệu sai thế nào?</label>
      <textarea id={id} rows={2} maxLength={2000} required autoFocus value={content} onChange={(e) => setContent(e.target.value)}
        placeholder="Ví dụ: Điểm thi đúng là 9, không phải 7."
        className="w-full rounded-lg border border-[#CBD5E1] bg-white px-3 py-2 text-sm outline-none focus-visible:border-[#B4232D] focus-visible:ring-2 focus-visible:ring-[#B4232D]/20" />
      {create.error ? <p role="alert" className="text-xs text-[#B91C1C]">{errorText(create.error)}</p> : null}
      <div className="flex flex-wrap gap-2">
        <Button type="submit" size="sm" className="bg-[#B4232D] text-white hover:bg-[#941C25]" disabled={create.isPending || !content.trim()}>
          {create.isPending ? "Đang gửi..." : "Gửi báo cáo"}</Button>
        <Button type="button" variant="ghost" size="sm" onClick={() => setOpen(false)}>Huỷ</Button>
      </div>
    </form> : <Button type="button" variant="ghost" size="sm" className="min-h-9 text-[#475569] hover:bg-[#FFF1F2] hover:text-[#B4232D]" onClick={() => setOpen(true)}>
      <Flag aria-hidden="true" />Báo dữ liệu sai
    </Button>}
  </div>;
}

/** Danh sách báo cáo của ứng viên kèm kết quả xử lý. */
export function MyDataReports() {
  const { data, error, refetch } = useMyDataReports();
  if (error) return <Alert variant="destructive">{errorText(error)} <Button variant="outline" size="sm" className={SECONDARY_CTA} onClick={() => refetch()}>Thử lại</Button></Alert>;
  if (!data || data.length === 0) return null;
  return <section aria-label="Báo cáo dữ liệu sai của tôi"><Card>
    <CardHeader>
      <h2 className={SECTION_TITLE}>Báo cáo dữ liệu sai của tôi <span className="font-normal text-[#64748B]">· {data.length}</span></h2>
      <p className={META}>Kết quả quản trị xử lý các bằng chứng bạn đã báo sai.</p>
    </CardHeader>
    <CardContent>
      <ul className="divide-y divide-[#E2E8F0]">
        {data.map((report) => <li key={report.id} className="space-y-1.5 py-3 first:pt-0">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="text-sm font-semibold text-[#051A53]">{report.evidenceTitle} · {report.skillName}</span>
            <StatusBadge status={report.status} />
          </div>
          <p className={META}>Bạn báo ({formatDateTime(report.createdAt)}): {report.content}</p>
          {report.status !== "OPEN" ? <p className="text-sm text-[#334155]">Kết quả ({formatDateTime(report.resolvedAt)}): {report.resolution}</p> : null}
        </li>)}
      </ul>
    </CardContent>
  </Card></section>;
}
