"use client";

import Link from "next/link";
import { RecruitmentListSearch } from "./recruitment-list-search";
import { useRouter, useSearchParams } from "next/navigation";
import { skipToken, useQuery } from "@tanstack/react-query";
import { ArrowUpRight, Inbox } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { ApplicationStatusBadge } from "@/app/components/applications/application-status-badge";
import { APPLICATION_STATUS, formatApplicationDate, isApplicationStatus } from "@/config/application-status";
import { useAuthGuard } from "@/hooks/use-auth-guard";
import { useAuthStore } from "@/hooks/use-auth-store";
import { hrApplicationService } from "@/services/hr-application.service";
import { ApiError, getErrorMessage } from "@/services/api";
import { jobService } from "@/services/job.service";
import { HR_APPLICATION_LIST_PATH, HR_ONBOARDING_LABELS, hrListReturnUrl, parseOnboardingFilter } from "./application-navigation";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { Tabs, TabsList, TabsTrigger, TabsContent } from "@/app/components/ui/tabs";
import { RecruitmentBoardView } from "@/app/components/recruitment-board/recruitment-board";

const statusOptions = [
  { value: "", label: "Tất cả trạng thái" },
  ...Object.entries(APPLICATION_STATUS).flatMap(([value, info]) => value === "HIRED"
    ? [{ value, label: "Đã nhận offer (tất cả)" }, ...Object.entries(HR_ONBOARDING_LABELS).map(([filter, label]) => ({ value: filter, label }))]
    : [{ value, label: info.label }]),
];

export function HrApplicationList({ jobId }: { jobId?: string }) {
  const allowed = useAuthGuard({ roles: ["HR"] });
  const viewerId = useAuthStore(state => state.user?.id), token = useAuthStore(state => state.token);
  const search = useSearchParams();
  const view = jobId && search.get("view") === "board" ? "board" : "list";
  const router = useRouter();
  const companyId = useAuthStore(state => state.user?.companyId);
  const job = useQuery({ queryKey: ["hr-application-job", viewerId, token, jobId], queryFn: jobId ? async ({ signal }) => {
    const value = await jobService.get(jobId, signal);
    if (value.companyId !== companyId) throw new ApiError(404, "NOT_FOUND", "Không tìm thấy JD.");
    return value;
  } : skipToken, enabled: allowed, retry: false, staleTime: 0, refetchOnMount: "always" });
  const baseUrl = jobId ? `/hr/recruitment/jobs/${encodeURIComponent(jobId)}` : HR_APPLICATION_LIST_PATH;
  const q = (search.get("q") ?? "").trim();
  const rawStatus = search.get("status");
  const onboarding = !rawStatus || rawStatus === "HIRED" ? parseOnboardingFilter(search.get("onboarding")) : undefined;
  const status = onboarding ? "HIRED" : isApplicationStatus(rawStatus) ? rawStatus : undefined;
  const statusOption = onboarding ?? status ?? "";
  const statusLabel = statusOptions.find(option => option.value === statusOption)?.label;
  const rawPage = Number(search.get("page") ?? 1);
  const page = Number.isInteger(rawPage) && rawPage > 0 ? rawPage : 1;
  // Workflow actions can change status and filter membership while this list is unmounted.
  const query = useQuery({ queryKey: ["hr-applications", viewerId, token, jobId, status, onboarding, page, q], queryFn: ({ signal }) => hrApplicationService.listHr({ jobId, status, onboarding, page, size: 20, q: q || undefined }, signal), enabled: allowed && (!jobId || job.isSuccess) && view === "list", staleTime: 0, refetchOnMount: "always" });
  function navigate(changes: Record<string, string>) {
    const next = new URLSearchParams(search.toString());
    for (const [key, value] of Object.entries(changes)) { if (value) next.set(key, value); else next.delete(key); }
    router.push(`${baseUrl}${next.size ? `?${next}` : ""}`, { scroll: false });
  }
  if (!allowed) return null;
  const filtered = Boolean(status || q);
  const boardFiltered = view === "board" && Boolean(search.get("minScore") || search.get("maxScore") || (search.get("matchState") && search.get("matchState") !== "ALL"));
  const listUrl = `${baseUrl}${search.size ? `?${search}` : ""}`;
  const href = (id: string) => `/hr/recruitment/${id}?${new URLSearchParams({ returnTo: listUrl })}`;
  const data = query.isError || query.isFetching ? undefined : query.data;
  const jdQuery = new URLSearchParams();
  if (search.get("jdStatus")) jdQuery.set("status", search.get("jdStatus")!);
  if (search.get("jdPage")) jdQuery.set("page", search.get("jdPage")!);
  if (search.get("jdQ")) jdQuery.set("q", search.get("jdQ")!);
  const jdUrl = hrListReturnUrl(`/hr/recruitment${jdQuery.size ? `?${jdQuery}` : ""}`);
  if (jobId && job.isPending) return <div role="status">Đang tải JD…</div>;
  if (jobId && job.isError) return <div className="hr-page"><Link href={jdUrl}>Danh sách JD</Link><div className="hr-surface" role="alert">{getErrorMessage(job.error)}<Button variant="outline" onClick={() => job.refetch()}>Thử lại</Button></div></div>;
  const filters = <section className="hr-surface hr-filter-bar" aria-label="Bộ lọc hồ sơ">
      <RecruitmentListSearch value={q} label="Tìm kiếm ứng viên" placeholder="Nhập tên ứng viên…" onSearch={value => navigate({ q: value, page: "" })} />
      <div className="min-w-0 flex-1"><label htmlFor="hr-status-filter">Trạng thái</label><SelectMenu id="hr-status-filter" value={statusOption} onValueChange={value => {
        const selection = parseOnboardingFilter(value);
        navigate({ status: selection ? "HIRED" : value, onboarding: selection ?? "", page: "", applicationId: "", boardTab: "" });
      }} options={statusOptions} /></div>
      {(filtered || boardFiltered) && <Button variant="outline" onClick={() => navigate({ status: "", onboarding: "", q: "", page: "", ...(view === "board" ? { minScore: "", maxScore: "", matchState: "" } : {}) })}>Xoá bộ lọc</Button>}
    </section>;
  const list = <div className="space-y-4">
    {(query.isPending || query.isFetching) && <div role="status" aria-label="Đang tải hồ sơ" className="hr-surface space-y-4"><p>Đang tải hồ sơ…</p>{[1, 2, 3].map(row => <div key={row} className="h-12 rounded-lg bg-muted motion-safe:animate-pulse" />)}</div>}
    {query.isError && <div role="alert" className="hr-surface"><p>{getErrorMessage(query.error)}</p><Button variant="outline" className="mt-3" onClick={() => query.refetch()}>Thử lại</Button></div>}
    {data && <>
      <div className="hr-results" role="status"><p><strong className="text-foreground">{data.total}</strong> hồ sơ{filtered ? " phù hợp bộ lọc" : " ứng tuyển"}</p>{filtered && <span>Đang lọc: {[status && statusLabel, q && `Tên: ${q}`].filter(Boolean).join(" · ")}</span>}</div>
      {data.items.length === 0 ? <div className="hr-surface py-12 text-center"><Inbox className="mx-auto mb-4 size-9 text-primary" aria-hidden="true" /><h2 className="text-xl font-semibold">Chưa có hồ sơ phù hợp</h2><p className="hr-description">{filtered ? "Thử bỏ bộ lọc để xem các hồ sơ khác." : "Hồ sơ sẽ xuất hiện tại đây khi ứng viên nộp đơn vào tin tuyển dụng."}</p></div> : <>
        <div className="hr-table-container hr-desktop-applications"><table className="hr-table"><caption className="sr-only">Danh sách hồ sơ ứng tuyển</caption><thead><tr>{["Ứng viên", "Vị trí", "Ngày ứng tuyển", "Trạng thái", ""].map((title, index) => <th scope="col" key={index}>{title || <span className="sr-only">Thao tác</span>}</th>)}</tr></thead><tbody>{data.items.map(item => <tr key={item.id}>
          <td className="font-semibold text-heading">{item.candidateName}</td><td>{item.jobTitle}</td><td className="text-sm text-muted-foreground">{formatApplicationDate(item.createdAt)}</td><td><ApplicationStatusBadge status={item.status} onboardConfirmedAt={item.onboardConfirmedAt} /></td><td><Link href={href(item.id)} aria-label={`Xem hồ sơ ${item.candidateName}`} className="gap-1 whitespace-nowrap">Xem hồ sơ<ArrowUpRight size={16} aria-hidden="true" /></Link></td>
        </tr>)}</tbody></table></div>
        <div className="hr-mobile-applications space-y-4">{data.items.map(item => <article key={item.id} className="hr-surface break-words"><div className="flex flex-wrap items-start justify-between gap-2"><h2 className="text-lg font-semibold">{item.candidateName}</h2><ApplicationStatusBadge status={item.status} onboardConfirmedAt={item.onboardConfirmedAt} /></div><p className="mt-3">{item.jobTitle}</p><p className="mt-1 text-xs text-muted-foreground">Nộp ngày {formatApplicationDate(item.createdAt)}</p><Link href={href(item.id)} className="mt-3 inline-flex min-h-11 items-center gap-2 font-semibold text-primary" aria-label={`Xem hồ sơ ${item.candidateName}`}>Xem hồ sơ<ArrowUpRight size={16} aria-hidden="true" /></Link></article>)}</div>
      </>}
      <nav className="hr-results" aria-label="Phân trang hồ sơ"><span>Trang {page} / {Math.max(1, Math.ceil(data.total / data.size))}</span><div className="flex gap-2"><Button variant="outline" disabled={query.isFetching || page <= 1} onClick={() => navigate({ page: String(page - 1) })}>Trước</Button><Button variant="outline" disabled={query.isFetching || page * data.size >= data.total} onClick={() => navigate({ page: String(page + 1) })}>Sau</Button></div></nav>
    </>}
  </div>;
  return <div className="hr-page">
    <Link href={jdUrl} className="inline-flex min-h-11 items-center text-sm text-primary">Danh sách JD</Link>
    <TaskBanner
      title={job.data?.title ?? "Hồ sơ của tất cả JD"}
      eyebrow="Hồ sơ ứng tuyển"
      description={jobId
        ? "Sàng lọc và theo dõi tiến trình của từng ứng viên bằng danh sách hoặc bảng tuyển dụng."
        : "Tìm kiếm và lọc hồ sơ ứng tuyển từ tất cả tin tuyển dụng của công ty."}
      illustration="applications" compact
    />
    {jobId ? <Tabs value={view} onValueChange={value => navigate({ view: value === "board" ? "board" : "", applicationId: "", boardTab: "" })}>
      <TabsList aria-label="Cách hiển thị hồ sơ" className="max-w-md">
        <TabsTrigger value="list" className="min-h-11">Danh sách</TabsTrigger>
        <TabsTrigger value="board" className="min-h-11">Bảng tuyển dụng</TabsTrigger>
      </TabsList>
      {filters}
      <TabsContent value="board"><RecruitmentBoardView jobId={jobId} role="HR" embedded /></TabsContent>
      <TabsContent value="list">{list}</TabsContent>
    </Tabs> : <>{filters}{list}</>}
  </div>;
}
