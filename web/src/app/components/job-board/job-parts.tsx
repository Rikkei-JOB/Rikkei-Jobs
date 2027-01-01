"use client";

import { useState, type FormEvent, type MouseEvent } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Briefcase, CalendarClock, CircleDollarSign, Clock, Flame, Heart, MapPin, Search, Sparkles } from "lucide-react";
import { CompanyMark } from "@/app/components/company/company-mark";
import { CoverThumbnail } from "@/app/components/media/cover-thumbnail";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { usePrefetchBoardJob, useSavedJobs } from "@/hooks/use-job-board";
import { LEVEL_LABEL, WORK_MODE_LABEL, formatDate } from "@/app/components/job/job-labels";
import { CITIES, formatSalary, isHotJob, isNewJob, postedAgo, type BoardCompany, type BoardJob } from "@/services/job-board.service";

const DESKTOP_QUERY = "(min-width: 1024px)";

const MARK_SIZE = { sm: 44, md: 64, lg: 96 } as const;

/** Logo công ty (dùng CompanyMark của trang công ty): ảnh logo nếu có, không thì ô chữ cái. */
export function CompanyLogo({ company, size = "sm" }: { company: Pick<BoardCompany, "name" | "logoUrl">; size?: keyof typeof MARK_SIZE }) {
  return <span className={`jb-logo jb-logo-${size}`}><CompanyMark name={company.name} logoUrl={company.logoUrl} size={MARK_SIZE[size]} /></span>;
}

export function Salary({ job }: { job: BoardJob }) {
  return <p className="jb-salary"><CircleDollarSign aria-hidden="true" />{formatSalary(job)}</p>;
}

/** Nhãn mức phù hợp của ứng viên với tin: màu theo ngưỡng DN-06, luôn kèm chữ số để không chỉ dựa vào màu. */
export function MatchBadge({ score }: { score: number | null | undefined }) {
  if (score == null) return null;
  const level = score < 50 ? "low" : score < 80 ? "mid" : "high";
  return <span className={`jb-match jb-match-${level}`} aria-label={`Mức phù hợp ${score}%`}>{score}% khớp</span>;
}

export function JobBadges({ job }: { job: BoardJob }) {
  const hot = isHotJob(job);
  const fresh = isNewJob(job.createdAt);
  if (!hot && !fresh) return null;
  return <span className="jb-badges">
    {hot && <span className="jb-badge jb-badge-hot"><Flame aria-hidden="true" />Hot</span>}
    {fresh && <span className="jb-badge jb-badge-new"><Sparkles aria-hidden="true" />Mới</span>}
  </span>;
}

export function SaveJobButton({ jobId, jobTitle, large = false }: { jobId: string; jobTitle: string; large?: boolean }) {
  const { isSaved, toggle } = useSavedJobs();
  const saved = isSaved(jobId);
  return <button type="button" className={large ? "jb-save-lg" : "jb-save"} aria-pressed={saved}
    aria-label={saved ? `Bỏ lưu ${jobTitle}` : `Lưu ${jobTitle}`} title={saved ? "Bỏ lưu" : "Lưu việc làm"} onClick={() => toggle(jobId)}>
    <Heart aria-hidden="true" fill={saved ? "currentColor" : "none"} />
  </button>;
}

/**
 * Thẻ tin: cả thẻ bấm được nhờ link tiêu đề phủ kín thẻ (nút Lưu nằm trên lớp phủ).
 * Có `onSelect` thì trên màn rộng chỉ đổi tin đang xem nhanh thay vì chuyển trang.
 */
export function JobCard({ job, href, selected = false, onSelect }: { job: BoardJob; href: string; selected?: boolean; onSelect?(id: string): void }) {
  const prefetch = usePrefetchBoardJob();
  function handleClick(event: MouseEvent<HTMLAnchorElement>) {
    if (!onSelect || event.metaKey || event.ctrlKey || event.shiftKey || event.button !== 0) return;
    if (!window.matchMedia(DESKTOP_QUERY).matches) return;
    event.preventDefault();
    onSelect(job.id);
  }
  return <article className="jb-card" aria-current={selected ? "true" : undefined}>
    <div className="jb-card-top"><span>Đăng {postedAgo(job.createdAt).toLowerCase()}</span><span className="jb-card-flags"><MatchBadge score={job.matchScore} /><JobBadges job={job} /></span></div>
    <h3 className="jb-card-title"><Link href={href} onClick={handleClick} onMouseEnter={() => prefetch(job.id)} onFocus={() => prefetch(job.id)} className="jb-card-link">{job.title}</Link></h3>
    <div className="jb-card-company"><CompanyLogo company={job.company} /><span>{job.company.name}</span><CoverThumbnail url={job.coverImage} className="ml-auto" /></div>
    <Salary job={job} />
    <div className="jb-card-divider" />
    <div className="jb-meta">
      {job.workMode && <span><Briefcase aria-hidden="true" />{WORK_MODE_LABEL[job.workMode]}</span>}
      {job.city && <span><MapPin aria-hidden="true" />{job.city}</span>}
      {job.level && <span><Clock aria-hidden="true" />{LEVEL_LABEL[job.level]}</span>}
      {job.deadline && <span><CalendarClock aria-hidden="true" />Hạn nộp {formatDate(job.deadline)}</span>}
    </div>
    {job.skills.length > 0 && <div className="jb-tags">{job.skills.slice(0, 4).map(skill => <span key={skill} className="jb-tag">{skill}</span>)}</div>}
    <SaveJobButton jobId={job.id} jobTitle={job.title} />
  </article>;
}

export interface JobSearchValues { q: string; city: string; position: string }

/** Ô tìm kiếm lớn (thành phố + từ khoá, tuỳ chọn vị trí): gọi `onSearch` nếu có, không thì điều hướng tới trang danh sách. */
export function JobSearchForm({ basePath, initialQuery = "", initialCity = "all", initialPosition = "", withPosition = false, onSearch }: {
  basePath: string; initialQuery?: string; initialCity?: string; initialPosition?: string;
  /** Hiện thêm ô "Vị trí" (chỉ trang danh sách việc làm dùng). */
  withPosition?: boolean;
  /** Có thì gọi hàm này khi tìm kiếm (giữ nguyên các bộ lọc khác); không có thì điều hướng tới `basePath` như cũ. */
  onSearch?(values: JobSearchValues): void;
}) {
  const router = useRouter();
  const [query, setQuery] = useState(initialQuery);
  const [city, setCity] = useState(initialCity);
  const [position, setPosition] = useState(initialPosition);
  function submit(event: FormEvent) {
    event.preventDefault();
    const values = { q: query.trim(), city, position: withPosition ? position.trim() : "" };
    if (onSearch) {
      onSearch(values);
      return;
    }
    const params = new URLSearchParams();
    if (values.q) params.set("q", values.q);
    if (values.city !== "all") params.set("city", values.city);
    if (values.position) params.set("position", values.position);
    router.push(`${basePath}${params.size ? `?${params}` : ""}`, { scroll: false });
  }
  return <form className="jb-search" role="search" onSubmit={submit} aria-label="Tìm việc làm">
    <div className="jb-search-city">
      <SelectMenu aria-label="Thành phố" value={city} onValueChange={setCity} icon={<MapPin />} className="ui-select-trigger jb-city-trigger"
        options={[{ value: "all", label: "Tất cả thành phố" }, ...CITIES.map(name => ({ value: name, label: name }))]} />
    </div>
    <label className="jb-search-keyword"><span className="sr-only">Từ khoá</span><Search aria-hidden="true" />
      <input type="search" value={query} onChange={event => setQuery(event.target.value)} placeholder="Kỹ năng, vị trí, công ty… (vd: Java, React, Data)" /></label>
    {withPosition && <label className="jb-search-keyword jb-search-position"><span className="sr-only">Vị trí</span><Briefcase aria-hidden="true" />
      <input type="search" value={position} onChange={event => setPosition(event.target.value)} placeholder="Vị trí (vd: Backend Developer)" /></label>}
    <button type="submit" className="jb-search-submit"><Search aria-hidden="true" />Tìm kiếm</button>
  </form>;
}

/** Gợi ý từ khoá: các kỹ năng xuất hiện nhiều nhất trong tin đang tuyển (truyền từ dữ liệu đã tải). */
export function SkillSuggestions({ basePath, skills }: { basePath: string; skills: string[] }) {
  if (skills.length === 0) return null;
  return <div className="jb-suggest"><span>Gợi ý cho bạn:</span>
    {skills.slice(0, 6).map(skill => <Link key={skill} href={`${basePath}?q=${encodeURIComponent(skill)}`}>{skill}</Link>)}
  </div>;
}

/** Đếm kỹ năng theo số tin, nhiều trước. */
export function topSkills(jobs: Pick<BoardJob, "skills">[]) {
  const counts = new Map<string, number>();
  for (const job of jobs) for (const skill of job.skills) counts.set(skill, (counts.get(skill) ?? 0) + 1);
  return [...counts.entries()].sort((a, b) => b[1] - a[1]);
}
