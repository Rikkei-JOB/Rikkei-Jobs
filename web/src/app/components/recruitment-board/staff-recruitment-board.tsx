"use client";
import { useState } from "react";
import { useSearchParams, useRouter, usePathname } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { useAuthGuard } from "@/hooks/use-auth-guard";
import { useAuthStore } from "@/hooks/use-auth-store";
import { staffCompanyService } from "@/services/staff-company.service";
import { staffJobService } from "@/services/staff-job.service";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { ListLoading, ListError } from "@/app/components/ui/list-feedback";
import { RecruitmentBoardView } from "./recruitment-board";
export function StaffRecruitmentBoard() {
  const allowed = useAuthGuard({ roles: ["STAFF"] }),
    token = useAuthStore((s) => s.token),
    search = useSearchParams(),
    router = useRouter(),
    path = usePathname();
  const [companySearch, setCompanySearch] = useState(""),
    [jobSearch, setJobSearch] = useState("");
  const companyId = search.get("companyId") || "",
    jobId = search.get("jobId") || "";
  const companies = useQuery({
    queryKey: ["board-companies", token, companySearch],
    queryFn: () =>
      staffCompanyService.list({ page: 1, size: 100, q: companySearch }),
    enabled: allowed,
  });
  const jobs = useQuery({
    queryKey: ["board-jobs", token, companyId, jobSearch],
    queryFn: () =>
      staffJobService.list({ companyId, page: 1, size: 100, q: jobSearch }),
    enabled: allowed && !!companyId,
  });
  function select(company: string, job: string) {
    const next = new URLSearchParams();
    if (company) next.set("companyId", company);
    if (job) next.set("jobId", job);
    router.push(`${path}?${next}`);
  }
  if (!allowed) return null;
  return (
    <div className="utb-page">
      {!jobId && (
        <TaskBanner
          eyebrow="QUẢN LÝ TUYỂN DỤNG"
          title="Bảng tuyển dụng"
          description="Chọn doanh nghiệp và tin tuyển dụng để theo dõi hồ sơ"
          illustration="applications"
          compact
        />
      )}
      <div className="utb-toolbar">
        <label>
          Tìm doanh nghiệp
          <input
            value={companySearch}
            onChange={(e) => setCompanySearch(e.target.value)}
          />
        </label>
        <label>
          Doanh nghiệp
          <SelectMenu
            aria-label="Doanh nghiệp"
            value={companyId}
            onValueChange={(v) => select(v, "")}
            placeholder="Chọn doanh nghiệp"
            options={(companies.data?.items ?? []).map((c) => ({
              value: c.id,
              label: c.name,
            }))}
          />
        </label>
        <label>
          Tìm tin tuyển dụng
          <input
            disabled={!companyId}
            value={jobSearch}
            onChange={(e) => setJobSearch(e.target.value)}
          />
        </label>
        <label>
          Tin tuyển dụng
          <SelectMenu
            aria-label="Tin tuyển dụng"
            value={jobId}
            disabled={!companyId}
            onValueChange={(v) => select(companyId, v)}
            placeholder="Chọn tin tuyển dụng"
            options={(jobs.data?.items ?? []).map((j) => ({
              value: j.id,
              label: j.title,
            }))}
          />
        </label>
      </div>
      {((companies.data?.total ?? 0) > 100 ||
        (jobs.data?.total ?? 0) > 100) && (
        <p className="utb-meta">
          Hiển thị 100 lựa chọn đầu. Nhập tên để tìm trên toàn bộ danh sách.
        </p>
      )}
      {(companies.isPending || (companyId && jobs.isPending)) && <ListLoading />}
      {companies.error && <ListError error={companies.error} pending={companies.isFetching} retry={() => void companies.refetch()} />}
      {jobs.error && <ListError error={jobs.error} pending={jobs.isFetching} retry={() => void jobs.refetch()} />}
      {companies.isSuccess && companies.data.items.length === 0 && (
        <p className="utb-meta">Không tìm thấy công ty. Hãy đổi từ khóa hoặc kiểm tra lại danh sách công ty.</p>
      )}
      {companyId && jobs.isSuccess && jobs.data.items.length === 0 && (
        <p className="utb-meta">Không tìm thấy tin tuyển dụng. Hãy đổi từ khóa hoặc chọn công ty khác.</p>
      )}
      {jobId && companyId && (
        <RecruitmentBoardView
          key={`${token}:${jobId}`}
          jobId={jobId}
          role="STAFF"
        />
      )}
    </div>
  );
}
