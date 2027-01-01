"use client";

import Link from "next/link";
import { Briefcase, Building2, CalendarClock, Clock, Layers, MapPin, Users } from "lucide-react";
import { ApplyButton } from "@/app/components/applications/apply-button";
import { LEVEL_LABEL, TYPE_LABEL, WORK_MODE_LABEL, formatDate } from "@/app/components/job/job-labels";
import { IntroImageGallery } from "@/app/components/media/intro-image-gallery";
import { RichTextView } from "@/app/components/rich-text/rich-text-view";
import { isRichEmpty } from "@/lib/rich-text";
import { postedAgo, type BoardCompany, type BoardJobDetail } from "@/services/job-board.service";
import { JobMatchPanel } from "./job-match-panel";
import { CompanyLogo, JobBadges, Salary, SaveJobButton } from "./job-parts";

export const jobHref = (basePath: string, id: string) => `${basePath}/${encodeURIComponent(id)}`;
export const companyHref = (id: string) => `/companies/${encodeURIComponent(id)}`;

/** Nút ứng tuyển: dùng ApplyButton (DN-04) có sẵn hộp chọn CV; API công khai chỉ trả tin còn hạn. */
export function JobApplyAction({ job, mobile, loginReturnTo }: { job: BoardJobDetail; mobile?: boolean; loginReturnTo?: string }) {
  return <div className="career"><ApplyButton jobId={job.id} jobTitle={job.title} companyName={job.company.name} acceptingApplications mobile={mobile} loginReturnTo={loginReturnTo} /></div>;
}

/**
 * Chi tiết tin. `preview`: khung xem nhanh bên phải trang danh sách (tiêu đề dính trên cùng, có link mở trang riêng).
 * `page`: trang chi tiết, thông tin công ty nằm ở cột bên.
 */
export function JobDetailView({ job, basePath, variant, loginReturnTo }: { job: BoardJobDetail; basePath: string; variant: "preview" | "page"; loginReturnTo?: string }) {
  const TitleTag = variant === "page" ? "h1" : "h2";
  return <article aria-label={job.title}>
    <header className="jb-detail-head">
      <div className="jb-detail-company"><CompanyLogo company={job.company} size="md" />
        <div><Link href={companyHref(job.company.id)}>{job.company.name}</Link>{job.company.industry && <div className="jb-meta"><span>{job.company.industry}</span></div>}</div></div>
      <TitleTag className="jb-detail-title">{variant === "preview" ? <Link href={jobHref(basePath, job.id)}>{job.title}</Link> : job.title}</TitleTag>
      <Salary job={job} />
      <div className="jb-actions"><JobApplyAction job={job} loginReturnTo={loginReturnTo} /><SaveJobButton jobId={job.id} jobTitle={job.title} large /></div>
    </header>
    <div className="jb-detail-body">
      <JobMatchPanel jobId={job.id} />
      <div className="jb-facts">
        {(job.address || job.city) && <div><MapPin aria-hidden="true" /><span>{job.address ?? job.city}</span></div>}
        {job.workMode && <div><Briefcase aria-hidden="true" /><span>{WORK_MODE_LABEL[job.workMode]}{job.type ? ` · ${TYPE_LABEL[job.type]}` : ""}</span></div>}
        {job.level && <div><Layers aria-hidden="true" /><span>Cấp bậc: <strong>{LEVEL_LABEL[job.level]}</strong></span></div>}
        {job.quantity != null && <div><Users aria-hidden="true" /><span>Số lượng: <strong>{job.quantity}</strong></span></div>}
        <div><Clock aria-hidden="true" /><span>Đăng {postedAgo(job.createdAt).toLowerCase()} <JobBadges job={job} /></span></div>
        {job.deadline && <div><CalendarClock aria-hidden="true" /><span>Hạn nộp: <strong>{formatDate(job.deadline)}</strong></span></div>}
      </div>
      {job.skills.length > 0 && <section className="jb-detail-block"><h2>Kỹ năng</h2>
        <div className="jb-skills-row">{job.skills.map(skill => <Link key={skill} className="jb-tag" href={`${basePath}?q=${encodeURIComponent(skill)}`}>{skill}</Link>)}</div></section>}
      {!isRichEmpty(job.description) && <section className="jb-detail-block"><h2>Mô tả công việc</h2><RichTextView value={job.description} /></section>}
      {job.images?.length ? <section className="jb-detail-block"><h2>Hình ảnh</h2><IntroImageGallery images={job.images} altPrefix="Ảnh của JD" /></section> : null}
      {!isRichEmpty(job.requirements) && <section className="jb-detail-block"><h2>Yêu cầu công việc</h2><RichTextView value={job.requirements} /></section>}
      {!isRichEmpty(job.benefits) && <section className="jb-detail-block"><h2>Quyền lợi</h2><RichTextView value={job.benefits} /></section>}
      {variant === "preview" && <section className="jb-detail-block"><h2>Về {job.company.name}</h2><CompanySummary company={job.company} /></section>}
    </div>
  </article>;
}

export function CompanySummary({ company }: { company: BoardCompany & { description?: string | null } }) {
  return <div className="jb-company-card">
    <dl>
      {company.industry && <div><dt>Lĩnh vực</dt><dd>{company.industry}</dd></div>}
      {company.size && <div><dt>Quy mô</dt><dd>{company.size}</dd></div>}
      {company.city && <div><dt>Trụ sở</dt><dd>{company.city}</dd></div>}
    </dl>
    {!isRichEmpty(company.description) && <RichTextView value={company.description} className="jb-company-desc" />}
    <Link className="jb-link" href={companyHref(company.id)}><Building2 aria-hidden="true" />Xem trang công ty</Link>
  </div>;
}
