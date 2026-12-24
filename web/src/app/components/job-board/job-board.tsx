"use client";

import { Suspense, useEffect, useMemo, useRef } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { AlertCircle } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { LEVEL_LABEL, TYPE_LABEL, WORK_MODE_LABEL } from "@/app/components/job/job-labels";
import { useBoardJob, useBoardSearch, useSkillCatalog } from "@/hooks/use-job-board";
import { ApiError, getErrorMessage } from "@/services/api";
import { useAuthStore } from "@/hooks/use-auth-store";
import { SkillFilter } from "./skill-filter";
import { FilterChips, type FilterChip } from "./filter-chips";
import { type BoardFilters } from "@/services/job-board.service";
import { JobDetailView, jobHref } from "./job-detail";
import { EmptySearchArt } from "./illustrations";
import { JobCard, JobSearchForm, SkillSuggestions, topSkills } from "./job-parts";
import "./job-board.css";

const SALARY_LABEL = { lt15: "Dưới 15 triệu", "15to30": "15 - 30 triệu", gt30: "Trên 30 triệu" } as const;
const SKILL_ID = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i;

/** Tên tham số trên URL cho từng bộ lọc, để link chia sẻ được và nút Quay lại hoạt động đúng. */
const PARAM: Record<keyof BoardFilters, string> = { q: "q", position: "position", skills: "skills", city: "city", level: "level", workMode: "mode", type: "type", salary: "salary", sort: "sort" };

function oneOf<T extends string>(value: string | null, allowed: readonly T[]): T | "all" {
  return value && (allowed as readonly string[]).includes(value) ? (value as T) : "all";
}

function readFilters(params: URLSearchParams, validSkillIds: Set<string> | null, candidate: boolean): BoardFilters {
  // Giữ bộ lọc có UUID hợp lệ khi danh mục kỹ năng tạm thời không có dữ liệu.
  const skills = (params.get(PARAM.skills) ?? "").split(",").filter((id, index, all) =>
    all.indexOf(id) === index && (validSkillIds ? validSkillIds.has(id) : SKILL_ID.test(id)));
  const sort = params.get(PARAM.sort);
  return {
    q: params.get(PARAM.q) ?? "",
    position: params.get(PARAM.position) ?? "",
    skills,
    city: params.get(PARAM.city) || "all",
    level: oneOf(params.get(PARAM.level), Object.keys(LEVEL_LABEL) as (keyof typeof LEVEL_LABEL)[]),
    workMode: oneOf(params.get(PARAM.workMode), Object.keys(WORK_MODE_LABEL) as (keyof typeof WORK_MODE_LABEL)[]),
    type: oneOf(params.get(PARAM.type), Object.keys(TYPE_LABEL) as (keyof typeof TYPE_LABEL)[]),
    salary: oneOf(params.get(PARAM.salary), Object.keys(SALARY_LABEL) as (keyof typeof SALARY_LABEL)[]),
    // "Phù hợp nhất" chỉ có hiệu lực với ứng viên.
    sort: sort === "salary" ? "salary" : sort === "match" && candidate ? "match" : "newest",
  };
}

export function JobBoard({ basePath }: { basePath: string }) {
  return <Suspense fallback={null}><JobBoardContent basePath={basePath} /></Suspense>;
}

function JobBoardContent({ basePath }: { basePath: string }) {
  const params = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();
  const { data: catalog } = useSkillCatalog();
  const candidate = useAuthStore(s => s.user?.role === "CANDIDATE");
  const validSkillIds = useMemo(() => (catalog?.length ? new Set(catalog.map(skill => skill.id)) : null), [catalog]);
  const filters = useMemo(() => readFilters(new URLSearchParams(params.toString()), validSkillIds, candidate), [params, validSkillIds, candidate]);
  const search = useBoardSearch(filters);
  const jobs = useMemo(() => search.data?.pages.flatMap(page => page.items) ?? [], [search.data]);
  const total = search.data?.pages[0]?.total ?? 0;
  const selectedId = jobs.find(job => job.id === params.get("job"))?.id ?? jobs[0]?.id;
  const preview = useBoardJob(selectedId);
  const previewParams = new URLSearchParams(params.toString());
  if (selectedId) previewParams.set("job", selectedId);
  const suggestions = useMemo(() => topSkills(jobs).map(([skill]) => skill), [jobs]);
  const waitingForResults = search.isPending || search.isPlaceholderData;
  const matchUnavailable = filters.sort === "match" && search.error instanceof ApiError && search.error.status === 503;

  const previewRef = useRef<HTMLElement>(null);
  // Đổi tin đang xem nhanh thì đưa khung xem nhanh về đầu, như mở một trang mới.
  useEffect(() => { previewRef.current?.scrollTo({ top: 0 }); }, [selectedId]);

  /** Đổi bộ lọc thay thế mục lịch sử hiện tại (không chồng lịch sử mỗi lần chọn) và giữ vị trí cuộn. */
  function update(changes: Partial<Record<keyof BoardFilters | "job", string | null>>) {
    const next = new URLSearchParams(params.toString());
    for (const [key, value] of Object.entries(changes)) {
      const name = key === "job" ? "job" : PARAM[key as keyof BoardFilters];
      if (!value || value === "all" || (key === "sort" && value === "newest")) next.delete(name); else next.set(name, value);
    }
    if (!("job" in changes)) next.delete("job");
    router.replace(`${pathname}${next.size ? `?${next}` : ""}`, { scroll: false });
  }
  const clearAll = () => update({ q: null, position: null, skills: null, city: null, level: null, workMode: null, type: null, salary: null });

  const skillNames = new Map(catalog?.map(skill => [skill.id, skill.name]));
  const chips: FilterChip[] = [
    ...(filters.q ? [{ key: "q", label: `Từ khoá: “${filters.q}”`, onRemove: () => update({ q: null }) }] : []),
    ...(filters.position ? [{ key: "position", label: `Vị trí: ${filters.position}`, onRemove: () => update({ position: null }) }] : []),
    ...(filters.city !== "all" ? [{ key: "city", label: `Thành phố: ${filters.city}`, onRemove: () => update({ city: null }) }] : []),
    ...(filters.level !== "all" ? [{ key: "level", label: `Cấp bậc: ${LEVEL_LABEL[filters.level]}`, onRemove: () => update({ level: null }) }] : []),
    ...(filters.workMode !== "all" ? [{ key: "workMode", label: `Hình thức: ${WORK_MODE_LABEL[filters.workMode]}`, onRemove: () => update({ workMode: null }) }] : []),
    ...(filters.type !== "all" ? [{ key: "type", label: `Loại hợp đồng: ${TYPE_LABEL[filters.type]}`, onRemove: () => update({ type: null }) }] : []),
    ...(filters.salary !== "all" ? [{ key: "salary", label: `Mức lương: ${SALARY_LABEL[filters.salary]}`, onRemove: () => update({ salary: null }) }] : []),
    ...filters.skills.map(id => ({
      key: `skill:${id}`,
      label: `Kỹ năng: ${skillNames.get(id) ?? id}`,
      onRemove: () => update({ skills: filters.skills.filter(other => other !== id).join(",") || null }),
    })),
  ];
  const hasFilters = chips.length > 0;

  const filterSelects: { key: "level" | "workMode" | "type" | "salary"; label: string; allLabel: string; options: [string, string][] }[] = [
    { key: "level", label: "Cấp bậc", allLabel: "Tất cả cấp bậc", options: Object.entries(LEVEL_LABEL) },
    { key: "workMode", label: "Hình thức", allLabel: "Mọi hình thức", options: Object.entries(WORK_MODE_LABEL) },
    { key: "type", label: "Loại hợp đồng", allLabel: "Mọi loại hợp đồng", options: Object.entries(TYPE_LABEL) },
    { key: "salary", label: "Mức lương", allLabel: "Mọi mức lương", options: Object.entries(SALARY_LABEL) },
  ];

  return <div className="jb">
    <section className="jb-hero jb-hero-compact" aria-label="Tìm việc làm">
      <div className="jb-container jb-hero-inner">
        <JobSearchForm key={`${filters.q}:${filters.city}:${filters.position}`} basePath={basePath} withPosition
          initialQuery={filters.q} initialCity={filters.city} initialPosition={filters.position}
          onSearch={values => update(values)} />
        <SkillSuggestions basePath={basePath} skills={suggestions} />
      </div>
    </section>

    <div className="jb-container">
      <div className="jb-filters" role="group" aria-label="Bộ lọc">
        {filterSelects.map(filter => <SelectMenu key={filter.key} aria-label={filter.label} value={filters[filter.key]}
          onValueChange={value => update({ [filter.key]: value })} active={filters[filter.key] !== "all"} className="ui-select-trigger jb-filter-trigger"
          renderValue={(value, label) => (value === "all" ? filter.label : label)}
          options={[{ value: "all", label: filter.allLabel }, ...filter.options.map(([value, label]) => ({ value, label }))]} />)}
        <SkillFilter catalog={catalog ?? []} value={filters.skills} onChange={ids => update({ skills: ids.join(",") })} />
        {hasFilters && <button type="button" className="jb-filter-clear" onClick={clearAll}>Xoá bộ lọc</button>}
      </div>

      <div className="jb-results-head">
        <h2 aria-live="polite">{search.isError ? "Kết quả tìm việc" : waitingForResults ? "Đang tìm việc làm…" : <><em>{total}</em> việc làm{filters.q ? <> cho “{filters.q}”</> : ""}{filters.city !== "all" ? ` tại ${filters.city}` : ""}</>}</h2>
        <div className="jb-sort"><span id="jb-sort-label">Sắp xếp</span>
          <SelectMenu aria-label="Sắp xếp" value={filters.sort} onValueChange={value => update({ sort: value })} className="ui-select-trigger jb-sort-trigger"
            options={[{ value: "newest", label: "Mới nhất" }, { value: "salary", label: "Lương cao nhất" },
              ...(candidate ? [{ value: "match", label: "Phù hợp nhất" }] : [])]} /></div>
      </div>

      {search.error ? <div className="jb-empty" role="alert"><AlertCircle aria-hidden="true" /><h3>Chưa thể tải việc làm</h3><p>{getErrorMessage(search.error)}</p>
        <Button variant="outline" disabled={search.isFetching} onClick={() => search.refetch()}>{search.isFetching ? "Đang thử lại…" : "Thử lại"}</Button>
          {matchUnavailable && <Button onClick={() => update({ sort: "newest" })}>Sắp theo Mới nhất</Button>}</div>
        : waitingForResults && !jobs.length ? <div className="jb-board"><div className="jb-list" role="status" aria-label="Đang tải">{[0, 1, 2].map(i => <div key={i} className="jb-skeleton" />)}</div></div>
        : jobs.length === 0 ? <div className="jb-empty"><EmptySearchArt className="jb-empty-art" />
          <h3>{hasFilters ? "Không tìm thấy việc làm phù hợp" : "Chưa có tin tuyển dụng đang mở"}</h3>
          <p>{hasFilters ? "Thử bỏ bớt bộ lọc bên dưới hoặc dùng từ khoá ngắn hơn." : "Tin sẽ xuất hiện ở đây khi doanh nghiệp đăng và được cán bộ duyệt."}</p>
          {hasFilters && <><FilterChips chips={chips} /><Button variant="outline" onClick={clearAll}>Xoá bộ lọc</Button></>}</div>
        : <div className="jb-board" aria-busy={search.isPlaceholderData}>
          <div className="jb-list" style={search.isPlaceholderData ? { opacity: .6 } : undefined}>
            {jobs.map(job => <JobCard key={job.id} job={job} href={jobHref(basePath, job.id)}
              selected={job.id === selectedId} onSelect={id => update({ job: id })} />)}
            {!search.isPlaceholderData && search.hasNextPage && <Button variant="outline" className="h-11" disabled={search.isFetchingNextPage} onClick={() => search.fetchNextPage()}>
              {search.isFetchingNextPage ? "Đang tải…" : `Xem thêm việc làm (còn ${total - jobs.length})`}</Button>}
          </div>
          <aside ref={previewRef} className="jb-preview" aria-label="Xem nhanh việc làm" aria-busy={preview.isFetching}>
            {preview.data ? <JobDetailView key={preview.data.id} job={preview.data} basePath={basePath} variant="preview" loginReturnTo={`${basePath}?${previewParams}`} />
              : preview.error ? <div className="jb-empty" role="alert"><AlertCircle aria-hidden="true" /><h3>Chưa thể tải chi tiết</h3><p>{getErrorMessage(preview.error)}</p></div>
              : <div className="jb-detail-body"><div className="jb-skeleton" /><div className="jb-skeleton" style={{ marginTop: 16 }} /></div>}
          </aside>
        </div>}
    </div>
  </div>;
}
