"use client";
import Link from "next/link";
import { RecruitmentListSearch } from "./recruitment-list-search";
import { useRouter, useSearchParams } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { ArrowUpRight, BriefcaseBusiness } from "lucide-react";
import { useAuthGuard } from "@/hooks/use-auth-guard";
import { useAuthStore } from "@/hooks/use-auth-store";
import { jobKeys } from "@/hooks/use-my-jobs";
import { useJobApplicationStats } from "@/hooks/use-job-application-stats";
import { jobService } from "@/services/job.service";
import { getErrorMessage } from "@/services/api";
import { STATUS_LABEL } from "@/app/components/job/job-labels";
import { JobStatusBadge } from "@/app/components/job/job-status-badge";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { Button } from "@/app/components/ui/button";
import type { JobStatus } from "@/interface/job";
import { HR_APPLICATION_LIST_PATH } from "./application-navigation";

export function HrRecruitmentJobList() {
  const allowed = useAuthGuard({ roles: ["HR"] });
  const userId = useAuthStore(state => state.user?.id), token = useAuthStore(state => state.token);
  const search = useSearchParams(), router = useRouter();
  const q = (search.get("q") ?? "").trim();
  const rawStatus = search.get("status") ?? "";
  const status = Object.hasOwn(STATUS_LABEL, rawStatus) ? rawStatus as JobStatus : undefined;
  const rawPage = Number(search.get("page") ?? 1), page = Number.isInteger(rawPage) && rawPage > 0 ? rawPage : 1;
  const jobs = useQuery({ queryKey: [...jobKeys.list(userId, status, page), token, "recruitment", q], queryFn: ({ signal }) => jobService.listMine({ status, page, size: 20, q: q || undefined }, signal), enabled: allowed, staleTime: 0, refetchOnMount: "always" });
  const stats = useJobApplicationStats(allowed);
  function navigate(nextStatus: string, nextPage = 1, nextQ = q) {
    const query = new URLSearchParams();
    if (nextStatus) query.set("status", nextStatus);
    if (nextQ) query.set("q", nextQ);
    if (nextPage > 1) query.set("page", String(nextPage));
    router.push(`/hr/recruitment${query.size ? `?${query}` : ""}`, { scroll: false });
  }
  function href(id: string) {
    const query = new URLSearchParams();
    if (status) query.set("jdStatus", status);
    if (page > 1) query.set("jdPage", String(page));
    if (q) query.set("jdQ", q);
    return `/hr/recruitment/jobs/${encodeURIComponent(id)}${query.size ? `?${query}` : ""}`;
  }
  if (!allowed) return null;
  return <div className="hr-page">
    <TaskBanner title="Hồ sơ ứng tuyển" eyebrow="Quản lý theo JD" description="Chọn một JD để xem ứng viên, sàng lọc hồ sơ và theo dõi tiến trình tuyển dụng." illustration="applications" compact>
      <Link href={HR_APPLICATION_LIST_PATH}>Xem hồ sơ của tất cả JD</Link>
    </TaskBanner>
    <section className="hr-surface hr-filter-bar" aria-label="Bộ lọc JD"><RecruitmentListSearch value={q} label="Tìm kiếm JD" placeholder="Nhập tên JD…" onSearch={value => navigate(status ?? "", 1, value)} /><div className="min-w-0 flex-1"><label htmlFor="recruitment-jd-status">Trạng thái tuyển dụng</label><SelectMenu id="recruitment-jd-status" value={status ?? ""} onValueChange={value => navigate(String(value))} options={[{ value: "", label: "Tất cả JD" }, ...Object.entries(STATUS_LABEL).map(([value, label]) => ({ value, label }))]} /></div></section>
    {stats.isError && <div role="alert" className="hr-surface"><p>Chưa tải được số hồ sơ.</p><Button variant="outline" onClick={() => stats.refetch()}>Thử tải thống kê</Button></div>}
    {jobs.isFetching && <div role="status" className="hr-surface">Đang tải JD…</div>}
    {jobs.isError && <div role="alert" className="hr-surface"><p>{getErrorMessage(jobs.error)}</p><Button variant="outline" onClick={() => jobs.refetch()}>Thử lại</Button></div>}
    {jobs.data && !jobs.isFetching && !jobs.isError && <>
      <p role="status" className="hr-results">{jobs.data.total} JD{status ? ` · ${STATUS_LABEL[status]}` : ""}</p>
      {!jobs.data.items.length ? <div className="hr-surface py-12 text-center"><BriefcaseBusiness className="mx-auto mb-4 size-9 text-primary" aria-hidden="true" /><h2 className="text-xl font-semibold">Chưa có JD phù hợp</h2><p className="hr-description">{q ? "Thử từ khóa khác hoặc xoá từ khóa để xem thêm JD." : status ? "Thử chọn trạng thái khác để xem thêm JD." : "JD của công ty sẽ xuất hiện tại đây."}</p></div> : <div className="grid gap-4 sm:grid-cols-2">{jobs.data.items.map(job => {
        const total = stats.isError ? undefined : stats.byJob.get(job.id)?.totalApplications;
        return <Link key={job.id} href={href(job.id)} className="hr-surface group flex min-w-0 flex-col gap-4 hover:border-primary focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-primary"><div className="flex flex-wrap items-start justify-between gap-3"><h2 className="min-w-0 break-words text-lg font-semibold text-heading">{job.title}</h2><JobStatusBadge status={job.status} /></div><p className="text-sm text-muted-foreground">{total == null ? (stats.isPending ? "Đang tải số hồ sơ…" : "Số hồ sơ: chưa tải được") : `${total} hồ sơ ứng tuyển`}</p><span className="mt-auto inline-flex items-center gap-2 font-semibold text-primary">Xem ứng viên<ArrowUpRight size={16} aria-hidden="true" /></span></Link>;
      })}</div>}
      <nav className="hr-results" aria-label="Phân trang JD"><span>Trang {page} / {Math.max(1, Math.ceil(jobs.data.total / jobs.data.size))}</span><div className="flex gap-2"><Button variant="outline" disabled={page <= 1} onClick={() => navigate(status ?? "", page - 1)}>Trước</Button><Button variant="outline" disabled={page * jobs.data.size >= jobs.data.total} onClick={() => navigate(status ?? "", page + 1)}>Sau</Button></div></nav>
    </>}
  </div>;
}
