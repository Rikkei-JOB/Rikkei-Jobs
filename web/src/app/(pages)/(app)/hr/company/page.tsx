"use client"

import * as React from "react"
import Link from "next/link"
import { useRouter } from "next/navigation"
import { Alert } from "@/app/components/ui/alert"
import { TaskBanner } from "@/app/components/ui/task-banner"
import { Button } from "@/app/components/ui/button"
import { BranchList } from "@/app/components/company/branch-list"
import { CompanyHeader } from "@/app/components/company/company-header"
import { CompanyOpenJobs } from "@/app/components/company/company-open-jobs"
import { ConfirmDialog } from "@/app/components/job/confirm-dialog"
import { CompanyProfileForm, type CompanyTab } from "@/app/components/company/company-profile-form"
import { useAuthGuard } from "@/hooks/use-auth-guard"
import { useMyCompany } from "@/hooks/use-my-company"
import { useOpenJobs } from "@/hooks/use-my-jobs"
import { getErrorMessage } from "@/services/api"

/** Hồ sơ công ty của HR: đầu trang + 4 tab; hai tab đầu dùng chung một form với thanh lưu dính đáy. */
export default function HrCompanyPage() {
  const allowed = useAuthGuard({ roles: ["HR"] })
  const { data: company, error, isPending, refetch } = useMyCompany(allowed)
  const { data: openJobs = [], error: jobsError, isPending: jobsPending, refetch: refetchJobs } = useOpenJobs(allowed)
  const router = useRouter()
  const [dirty, setDirty] = React.useState(false)
  const [confirmLeave, setConfirmLeave] = React.useState(false)
  const [tab, setTab] = React.useState<CompanyTab>("intro")

  if (!allowed) return null

  const locked = company?.status === "LOCKED"
  const tabs: { id: CompanyTab; label: string }[] = [
    { id: "intro", label: "Giới thiệu" },
    { id: "contact", label: "Thông tin liên hệ" },
    { id: "branches", label: "Chi nhánh" },
    { id: "jobs", label: jobsPending || jobsError ? "Việc làm đang tuyển" : `Việc làm đang tuyển (${openJobs.length})` },
  ]

  return (
    <div className="hr-page">
      <TaskBanner
        eyebrow="Thông tin doanh nghiệp"
        title="Hồ sơ công ty"
        description="Giới thiệu doanh nghiệp để ứng viên hiểu hơn về nơi làm việc. Hồ sơ đầy đủ giúp tin tuyển dụng đáng tin cậy hơn."
        illustration="company"
      />
      <Link href="/hr/company/google" className="mb-6 inline-flex min-h-11 items-center text-sm font-medium text-primary underline">
        Kết nối Google Meet doanh nghiệp
      </Link>

      {isPending ? <p className="text-xs text-muted-foreground">Đang tải...</p> : null}

      {error ? (
        <Alert variant="destructive" className="flex items-center justify-between gap-2">
          <span>{getErrorMessage(error)}</span>
          <Button variant="outline" size="sm" onClick={() => refetch()}>
            Thử lại
          </Button>
        </Alert>
      ) : null}

      {company ? (
        <>
          <CompanyHeader
            titleAs="h2"
            company={company}
            subline={`MST ${company.taxCode} · ${company.status === "ACTIVE" ? "Đang hoạt động" : "Đang bị khoá"} · Liên hệ cán bộ để đổi`}
            actions={
              dirty ? (
                <Button size="sm" onClick={() => setConfirmLeave(true)}>
                  Xem như ứng viên
                </Button>
              ) : (
                <Button size="sm" render={<Link href="/hr/company/preview" />} nativeButton={false}>
                  Xem như ứng viên
                </Button>
              )
            }
            tabs={
              <div role="tablist" aria-label="Hồ sơ công ty" className="flex gap-1">
                {tabs.map((t) => (
                  <button
                    key={t.id}
                    type="button"
                    role="tab"
                    aria-selected={tab === t.id}
                    onClick={() => setTab(t.id)}
                    className={`-mb-px border-b-2 px-3 py-2.5 text-xs font-medium whitespace-nowrap ${
                      tab === t.id
                        ? "border-primary text-primary"
                        : "border-transparent text-muted-foreground hover:text-foreground"
                    }`}
                  >
                    {t.label}
                  </button>
                ))}
              </div>
            }
          />
          {locked ? <Alert>Công ty đang bị khoá, bạn chỉ xem được hồ sơ.</Alert> : null}
          <CompanyProfileForm company={company} disabled={locked} tab={tab} onTabChange={setTab} onDirtyChange={setDirty} />
          {tab === "branches" ? <BranchList locked={locked} /> : null}
          {tab === "jobs" ? (
            jobsError ? (
              <Alert variant="destructive" className="flex items-center justify-between gap-2">
                <span>{getErrorMessage(jobsError)}</span>
                <Button variant="outline" size="sm" onClick={() => refetchJobs()}>
                  Thử lại
                </Button>
              </Alert>
            ) : jobsPending ? (
              <p className="text-xs text-muted-foreground">Đang tải...</p>
            ) : (
              <CompanyOpenJobs jobs={openJobs} locked={locked} />
            )
          ) : null}
          {confirmLeave ? (
            <ConfirmDialog
              title="Rời trang khi chưa lưu?"
              description="Trang xem trước chỉ hiện bản đã lưu. Thay đổi chưa lưu sẽ mất."
              confirmLabel="Vẫn xem trước"
              cancelLabel="Ở lại"
              onConfirm={() => router.push("/hr/company/preview")}
              onCancel={() => setConfirmLeave(false)}
            />
          ) : null}
        </>
      ) : null}
    </div>
  )
}
