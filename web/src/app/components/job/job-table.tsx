"use client"

import Link from "next/link"
import { useRouter } from "next/navigation"
import { Users } from "lucide-react"
import { buttonVariants } from "@/app/components/ui/button"
import type { JobSummary } from "@/interface/job"
import type { JobApplicationStatsItem } from "@/interface/sourcing"
import { JobStatusBadge } from "@/app/components/job/job-status-badge"
import { JobRowMenu, type JobRowFeedback } from "@/app/components/job/job-row-menu"
import { deadlineHint } from "@/app/components/job/job-deadline"
import { LEVEL_LABEL, formatDate } from "@/app/components/job/job-labels"

interface JobTableProps {
  items: JobSummary[]
  companyLocked?: boolean
  onFeedback?: (feedback: JobRowFeedback | null) => void
  /** DN-03: số đơn theo JD, tải riêng sau bảng. undefined nghĩa là chưa có hoặc recruitment lỗi. */
  stats?: Map<string, JobApplicationStatsItem>
}

/** Gộp ba con số HR cần nhất; nhồi cả 6 trạng thái vào bảng đã chật sau DN-05 thì không đọc được. */
function Applicants({ jobId, row }: { jobId: string; row: JobApplicationStatsItem | undefined }) {
  // recruitment lỗi thì số đơn là gạch ngang, nhưng lối vào màn tìm ứng viên vẫn luôn có (NT-16).
  const parts: string[] = []
  if (row) {
    parts.push(`${Object.values(row.counts).reduce((sum, value) => sum + value, 0)}`)
    if (row.counts.INTERVIEW) parts.push(`${row.counts.INTERVIEW} PV`)
    if (row.counts.OFFER) parts.push(`${row.counts.OFFER} offer`)
  }
  return (
    <>
      <span>{parts.length ? parts.join(" · ") : "—"}</span>
      <Link
        href={`/hr/jobs/${jobId}/candidates`}
        onClick={(e) => e.stopPropagation()}
        className="mt-0.5 block text-[11px] text-primary hover:underline focus-visible:underline focus-visible:outline-none"
      >
        Tìm ứng viên
      </Link>
    </>
  )
}

/** Bảng JD của HR; bấm một dòng (hoặc liên kết ở tiêu đề, cho bàn phím) mở /hr/jobs/{id}. */
export function JobTable({ items, companyLocked = false, onFeedback, stats }: JobTableProps) {
  const router = useRouter()
  if (items.length === 0) {
    return <div className="hr-surface py-12 text-center"><h2 className="text-xl font-semibold">Chưa có tin tuyển dụng</h2>{companyLocked
      ? <p className="hr-description">Liên hệ cán bộ để mở khoá công ty trước khi tạo tin.</p>
      : <><p className="hr-description">Tạo tin để bắt đầu kết nối với ứng viên.</p>
        <Link className="mt-3 inline-block font-semibold text-primary underline" href="/hr/jobs/new">Tạo tin mới</Link></>}
    </div>
  }
  return (
    <div className="relative min-w-0 overflow-x-auto rounded-xl border bg-background" role="region" aria-label="Danh sách tin tuyển dụng" tabIndex={0}>
      <table className="hr-table hr-job-table">
        <caption className="sr-only">Tin tuyển dụng của công ty</caption>
        <thead className="bg-muted/50 text-muted-foreground">
          <tr>
            <th className="px-3 py-2 font-medium">Tiêu đề</th>
            <th className="px-3 py-2 font-medium">Cấp độ</th>
            <th className="px-3 py-2 font-medium">Hạn nộp</th>
            <th className="px-3 py-2 font-medium">Ứng viên</th>
            <th className="px-3 py-2 font-medium">Trạng thái</th>
            <th className="px-3 py-2 font-medium">Cập nhật</th>
            <th className="w-px px-3 py-2 font-medium">
              <span className="sr-only">Thao tác</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {items.map((job) => {
            const href = `/hr/jobs/${job.id}`
            const hint = job.deadline ? deadlineHint(job.deadline) : null
            return (
              <tr key={job.id} onClick={() => router.push(href)} className="cursor-pointer border-t hover:bg-muted/40 focus-within:bg-muted/40">
                <td className="max-w-72 px-3 py-2">
                  {/* stopPropagation: không để onClick của dòng điều hướng lần nữa. */}
                  <Link href={href} onClick={(e) => e.stopPropagation()} className="font-medium text-primary hover:underline focus-visible:underline focus-visible:outline-none">
                    {job.title}
                  </Link>
                  {job.status === "REJECTED" && job.rejectReason ? (
                    <p className="truncate text-[11px] text-red-600" title={job.rejectReason}>
                      Lý do trả lại: {job.rejectReason}
                    </p>
                  ) : (
                    <p className="text-[11px] text-muted-foreground">
                      {job.requiredSkillCount > 0 ? `${job.requiredSkillCount} kỹ năng bắt buộc` : "Chưa có kỹ năng bắt buộc"}
                    </p>
                  )}
                </td>
                <td data-label="Cấp độ" className="px-3 py-2">{job.level ? LEVEL_LABEL[job.level] : "—"}</td>
                <td data-label="Hạn nộp" className="px-3 py-2">
                  {formatDate(job.deadline)}
                  {hint ? <span className={hint.urgent ? "text-red-600" : "text-muted-foreground"}> · {hint.text}</span> : null}
                </td>
                <td data-label="Ứng viên" className="px-3 py-2" data-testid={`job-applicants-${job.id}`}>
                  <Applicants jobId={job.id} row={stats?.get(job.id)} />
                </td>
                <td data-label="Trạng thái" className="px-3 py-2">
                  <JobStatusBadge status={job.status} />
                </td>
                <td data-label="Cập nhật" className="px-3 py-2">{formatDate(job.updatedAt)}</td>
                <td className="px-3 py-2">
                  <div className="flex items-center gap-2">
                    <Link
                      href={`/hr/recruitment/jobs/${encodeURIComponent(job.id)}`}
                      onClick={(e) => e.stopPropagation()}
                      aria-label={`Xem hồ sơ ứng tuyển: ${job.title}`}
                      className={buttonVariants({ variant: "outline", size: "sm" })}
                    >
                      <Users aria-hidden="true" className="size-4" />
                      Xem hồ sơ ứng tuyển
                    </Link>
                    <JobRowMenu job={job} companyLocked={companyLocked} onFeedback={onFeedback} />
                  </div>
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
