"use client";

import { useEffect, useState, type FormEvent } from "react";
import { Download } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import type { PageResult } from "@/interface/company";
import type { RecruitmentCounts, RecruitmentFilters, RecruitmentReport, RecruitmentStep } from "@/interface/recruitment-report";
import { ApiError } from "@/services/api";
import { jobService } from "@/services/job.service";
import { staffCompanyService } from "@/services/staff-company.service";
import { staffJobService } from "@/services/staff-job.service";
import { downloadRecruitmentReport, getRecruitmentReport } from "@/services/recruitment-report.service";

const metrics = [
  ["views", "Lượt xem"], ["applications", "Ứng tuyển"], ["interviews", "Phỏng vấn"],
  ["offers", "Offer"], ["hires", "Nhận việc"],
] as const satisfies readonly (readonly [keyof RecruitmentCounts, string])[];
const steps: Record<RecruitmentStep, string> = {
  VIEW: "Lượt xem", APPLICATION: "Ứng tuyển", INTERVIEW: "Phỏng vấn", OFFER: "Offer", HIRED: "Nhận việc",
};
const numbers = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
const format = (value: number) => numbers.format(value);
const control = "h-10 min-w-0 w-full rounded-lg border border-[var(--control-border)] bg-card px-3 text-base sm:text-sm";
const panel = "min-w-0 rounded-xl border border-border bg-card p-4 sm:p-6";

function initialFilters(): RecruitmentFilters {
  const to = new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Ho_Chi_Minh" }).format(new Date());
  const start = new Date(to + "T00:00:00Z");
  start.setUTCDate(start.getUTCDate() - 29);
  return { from: start.toISOString().slice(0, 10), to };
}

async function allOptions<T>(fetchPage: (page: number) => Promise<PageResult<T>>, active: () => boolean) {
  const items: T[] = [];
  for (let page = 1; active(); page++) {
    const result = await fetchPage(page);
    items.push(...result.items);
    if (result.items.length === 0 || page * result.size >= result.total) break;
  }
  return items;
}

function DailyChart({ days }: { days: RecruitmentReport["byDay"] }) {
  const [metric, setMetric] = useState<keyof RecruitmentCounts>("applications");
  const max = days.reduce((peak, row) => Math.max(peak, row.counts[metric]), 1);
  return (
    <section className={panel}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold text-heading">Hoạt động theo ngày</h2>
        <select aria-label="Chỉ số biểu đồ" value={metric} onChange={(event) => setMetric(event.target.value as keyof RecruitmentCounts)}
          className={control + " sm:!w-44"}>
          {metrics.map(([key, label]) => <option key={key} value={key}>{label}</option>)}
        </select>
      </div>
      <div className="mt-5 overflow-x-auto pb-2" tabIndex={0} aria-label="Biểu đồ hoạt động theo ngày">
        <ul className="flex min-w-full gap-2" style={{ width: Math.max(1, days.length) * 42 }}>
          {days.map(({ day, counts }) => (
            <li key={day} className="flex min-w-8 flex-1 flex-col items-center gap-1 text-xs text-muted-foreground"
              aria-label={day + " · " + format(counts[metric])}>
              <div className="flex h-36 w-full flex-col items-center justify-end gap-1 border-b border-border">
                <span>{format(counts[metric])}</span>
                <div className="w-4 rounded-t bg-[var(--brand)]" style={{ height: (counts[metric] / max) * 100 }}
                  aria-hidden="true" />
              </div>
              <span>{day.slice(8)}/{day.slice(5, 7)}</span>
            </li>
          ))}
        </ul>
      </div>
    </section>
  );
}

function ReportData({ report, staff }: { report: RecruitmentReport; staff: boolean }) {
  const peak = report.funnel.reduce((max, step) => Math.max(max, step.count), 1);
  return (
    <>
      <dl className="grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-5">
        {metrics.map(([key, label]) => (
          <div className={panel} key={key}>
            <dt className="text-sm text-muted-foreground">{label}</dt>
            <dd className="mt-2 text-2xl font-semibold tabular-nums text-heading">{format(report.totals[key])}</dd>
          </div>
        ))}
      </dl>
      <div className="grid gap-4 xl:grid-cols-2">
        <section className={panel}>
          <h2 className="text-lg font-semibold text-heading">Phễu theo số phát sinh</h2>
          <dl className="mt-4 space-y-3">
            {report.funnel.map(({ step, count }) => (
              <div key={step} className="grid grid-cols-[7rem_1fr_auto] items-center gap-3 text-sm">
                <dt>{steps[step]}</dt>
                <div className="h-3 overflow-hidden rounded-full bg-[var(--brand-soft)]" aria-hidden="true">
                  <div className="h-full rounded-full bg-[var(--brand)]" style={{ width: (count / peak) * 100 + "%" }} />
                </div>
                <dd className="min-w-6 text-right tabular-nums">{format(count)}</dd>
              </div>
            ))}
          </dl>
        </section>
        <section className={panel}>
          <h2 className="text-lg font-semibold text-heading">Tỷ lệ theo từng cặp bước</h2>
          <p className="mt-1 text-xs text-muted-foreground">Kết quả chuyển đổi hồ sơ tính đến hết ngày kết thúc.</p>
          <dl className="mt-4 divide-y divide-border">
            {report.conversions.map((item) => {
              const isPercent = item.unit === "PERCENT";
              return (
                <div key={item.toStep} className="flex flex-wrap justify-between gap-x-2 py-2 text-sm">
                  <dt>{isPercent ? steps[item.fromStep] + " → " + steps[item.toStep] : "Đơn trên 100 lượt xem"}</dt>
                  <dd className="font-medium tabular-nums">
                    {item.rate === null ? "—" : format(item.rate) + (isPercent ? "%" : "")}
                    {" (" + format(item.numerator) + "/" + format(item.denominator) + ")"}
                  </dd>
                </div>
              );
            })}
          </dl>
        </section>
      </div>
      <DailyChart days={report.byDay} />
      <section className={panel}>
        <h2 className="text-lg font-semibold text-heading">Theo JD</h2>
        {report.byJob.length === 0 ? <p className="mt-3 text-sm text-muted-foreground">Không có dữ liệu trong kỳ đã chọn.</p> : (
          <div className="mt-3 overflow-x-auto" tabIndex={0} aria-label="Bảng theo JD">
            <table className="w-full min-w-[40rem] text-sm">
              <thead className="border-b border-border text-muted-foreground">
                <tr>
                  <th scope="col" className="p-2 text-left">JD</th>
                  {staff && <th scope="col" className="p-2 text-left">Doanh nghiệp</th>}
                  {metrics.map(([key, label]) => <th scope="col" className="p-2 text-right" key={key}>{label}</th>)}
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {report.byJob.map((row) => (
                  <tr key={row.jobId}>
                    <th scope="row" className="p-2 text-left font-medium">{row.jobTitle}</th>
                    {staff && <td className="p-2">{row.companyName}</td>}
                    {metrics.map(([key]) => <td className="p-2 text-right tabular-nums" key={key}>{format(row.counts[key])}</td>)}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}

export function RecruitmentReportPage({ staff }: { staff: boolean }) {
  const [draft, setDraft] = useState(initialFilters);
  const [applied, setApplied] = useState(draft);
  const [report, setReport] = useState<RecruitmentReport | null>(null);
  const [error, setError] = useState("");
  const [exportError, setExportError] = useState("");
  const [exporting, setExporting] = useState(false);
  const [companies, setCompanies] = useState<{ id: string; name: string }[]>([]);
  const [jobs, setJobs] = useState<{ id: string; title: string }[]>([]);
  const [filterError, setFilterError] = useState("");

  useEffect(() => {
    const request = new AbortController();
    getRecruitmentReport(applied, request.signal)
      .then((fresh) => { if (!request.signal.aborted) setReport(fresh); })
      .catch((failure: unknown) => {
        if (!request.signal.aborted) {
          setError(failure instanceof ApiError && failure.status === 400
            ? failure.message : "Không tải được báo cáo. Vui lòng thử lại.");
        }
      });
    return () => request.abort();
  }, [applied]);

  useEffect(() => {
    if (!staff) return;
    let active = true;
    allOptions((page) => staffCompanyService.list({ page, size: 100 }), () => active)
      .then((items) => { if (active) setCompanies(items); })
      .catch(() => { if (active) setFilterError("Không tải được danh sách doanh nghiệp."); });
    return () => { active = false; };
  }, [staff]);

  useEffect(() => {
    let active = true;
    const load = staff
      ? allOptions((page) => staffJobService.list({ companyId: draft.companyId, page, size: 100 }), () => active)
      : allOptions((page) => jobService.listMine({ page, size: 100 }), () => active);
    load.then((items) => { if (active) setJobs(items); })
      .catch(() => { if (active) setFilterError("Không tải được danh sách JD."); });
    return () => { active = false; };
  }, [staff, draft.companyId]);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setReport(null);
    setError("");
    setExportError("");
    setApplied({ ...draft, courseName: draft.courseName?.trim() || undefined });
  }

  async function exportReport() {
    setExportError("");
    setExporting(true);
    try {
      await downloadRecruitmentReport(applied);
    } catch {
      setExportError("Không xuất được Excel. Vui lòng thử lại.");
    } finally {
      setExporting(false);
    }
  }

  return (
    <div className="space-y-4 text-[var(--body)] sm:space-y-6">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold text-heading sm:text-3xl">Báo cáo tuyển dụng</h1>
        <Button type="button" disabled={!report || exporting} onClick={exportReport}>
          <Download aria-hidden="true" /> {exporting ? "Đang xuất…" : "Xuất Excel"}
        </Button>
      </header>
      {exportError && <p role="alert" className="text-sm text-destructive">{exportError}</p>}
      <form onSubmit={submit} className={panel + " grid items-end gap-4 sm:grid-cols-3 " + (staff ? "xl:grid-cols-6" : "xl:grid-cols-4")}>
        <label className="min-w-0 space-y-2 text-sm font-medium">
          <span>Từ ngày</span>
          <input className={control} type="date" required max={draft.to} value={draft.from}
            onChange={(event) => setDraft({ ...draft, from: event.target.value })} />
        </label>
        <label className="min-w-0 space-y-2 text-sm font-medium">
          <span>Đến ngày</span>
          <input className={control} type="date" required min={draft.from} value={draft.to}
            onChange={(event) => setDraft({ ...draft, to: event.target.value })} />
        </label>
        {staff && (
          <label className="min-w-0 space-y-2 text-sm font-medium">
            <span>Doanh nghiệp</span>
            <select className={control} value={draft.companyId ?? ""} onChange={(event) => {
              setJobs([]);
              setDraft({ ...draft, companyId: event.target.value || undefined, jobId: undefined });
            }}>
              <option value="">Tất cả</option>
              {companies.map((company) => <option value={company.id} key={company.id}>{company.name}</option>)}
            </select>
          </label>
        )}
        <label className="min-w-0 space-y-2 text-sm font-medium">
          <span>JD</span>
          <select className={control} value={draft.jobId ?? ""}
            onChange={(event) => setDraft({ ...draft, jobId: event.target.value || undefined })}>
            <option value="">Tất cả</option>
            {jobs.map((job) => <option value={job.id} key={job.id}>{job.title}</option>)}
          </select>
        </label>
        {staff && (
          <label className="min-w-0 space-y-2 text-sm font-medium">
            <span>Khóa</span>
            <input className={control} value={draft.courseName ?? ""} placeholder="Tên khóa"
              onChange={(event) => setDraft({ ...draft, courseName: event.target.value })} />
          </label>
        )}
        <Button type="submit" variant="outline" className="h-10">Áp dụng</Button>
        {filterError && <p role="alert" className="text-sm text-destructive sm:col-span-3">{filterError}</p>}
      </form>
      {error ? <p role="alert" className={panel + " text-destructive"}>{error}</p>
        : report ? <ReportData report={report} staff={staff} />
          : <p role="status" className={panel}>Đang tải báo cáo…</p>}
    </div>
  );
}
