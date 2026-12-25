"use client"

import * as React from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Alert } from "@/app/components/ui/alert"
import { Button } from "@/app/components/ui/button"
import { Input } from "@/app/components/ui/input"
import { ListLoading } from "@/app/components/ui/list-feedback"
import { api, getErrorMessage } from "@/services/api"
import { useAuthGuard } from "@/hooks/use-auth-guard"
import type { Company, PageResult, StaffCompanyItem } from "@/interface/company"
import { useAuthStore } from "@/hooks/use-auth-store"


type RequestItem = {
  id: string; email: string; fullName: string; companyName: string | null; companyId: string | null; createdAt: string
  method: "EMAIL" | "GOOGLE"; industry: string; address: string; website: string; companyEmail: string
  companyPhone: string; companyType: string; gender: string; recruiterPhone: string
}

const path = "/auth/hr-requests"

const companiesPath = "/companies/hr-onboarding"

export function EmployerRequests() {
  const allowed = useAuthGuard({ roles: ["ADMIN", "STAFF"] })
  const userId = useAuthStore(s => s.user?.id)
  const client = useQueryClient()
  const [selected, select] = React.useState("")
  const [message, setMessage] = React.useState("")
  const queue = useQuery({
    queryKey: ["hr-requests", userId],
    queryFn: async () => (await api.get<RequestItem[]>(path)).data,
    enabled: allowed,
    refetchInterval: 60000,
  })

  if (!allowed) return null
  return (
    <section className="space-y-3 rounded-2xl border bg-background p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-base font-semibold">Đăng ký doanh nghiệp chờ duyệt {queue.data ? `(${queue.data.length})` : ""}</h2>
        <Button size="sm" variant="outline" disabled={queue.isFetching} onClick={() => queue.refetch()}>
          {queue.isError ? "Thử lại" : "Làm mới"}
        </Button>
      </div>
      {message ? <p role="status" className="text-sm">{message}</p> : null}
      {queue.isPending ? <ListLoading />
        : queue.isError ? <Alert variant="destructive">Không tải được yêu cầu duyệt.</Alert>
        : !queue.data.length ? <p className="text-sm text-muted-foreground">Chưa có yêu cầu mới. Chọn Làm mới để kiểm tra lại.</p>
        : queue.data.map(item => (
          <div key={item.id} className="space-y-3 border-t pt-3">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="min-w-0 text-sm [overflow-wrap:anywhere]">
                <strong>{item.fullName}</strong> · {item.email}
                <p className="text-muted-foreground">{item.method === "GOOGLE" ? "Google" : "Email"} · {item.companyName || "HR đã được cấp tài khoản"} · {new Date(item.createdAt).toLocaleString("vi-VN")}</p>
              </div>
              <Button size="sm" variant="outline" onClick={() => { select(item.id === selected ? "" : item.id); setMessage("") }}>
                {selected === item.id ? "Đóng" : "Xem xét"}
              </Button>
            </div>
            {item.id === selected ? <Review key={item.companyId} item={item} done={approved => {
              setMessage(approved ? "Đã duyệt tài khoản. Nhà tuyển dụng có thể đăng nhập." : "Đã từ chối yêu cầu.")
              select("")
              void client.invalidateQueries({ queryKey: ["google-request-companies"] })
              void queue.refetch()
            }} /> : null}
          </div>
        ))}
    </section>
  )
}

function Review({ item, done }: { item: RequestItem; done: (approved: boolean) => void }) {
  const [query, setQuery] = React.useState(item.companyName?.slice(0, 100) ?? "")
  const [choice, choose] = React.useState("")
  const [tax, setTax] = React.useState("")
  const companies = useQuery({
    queryKey: ["google-request-companies", item.id, item.companyId, query],
    queryFn: async () => item.companyId ? [(await api.get<Company>(companiesPath + "/" + item.companyId)).data]
      : (await api.get<PageResult<StaffCompanyItem>>(companiesPath, { params: { q: query.trim() } })).data.items,
  })
  const company = companies.data?.find(c => c.id === (item.companyId || choice))
  const create = useMutation({
    mutationFn: async () => (await api.post<Company>(companiesPath, {
      name: item.companyName, taxCode: tax.trim(), address: item.address, industry: item.industry, website: item.website || null,
    })).data,
    onSuccess: company => { setQuery(company.taxCode); choose(company.id) },
  })
  const decision = useMutation({
    mutationFn: async (approve: boolean) => {
      if (approve && !company) throw new Error("Thiếu doanh nghiệp")
      if (approve && company && !item.companyId) {
        await api.post(companiesPath + "/" + company.id + "/hr-accounts", { email: item.email, fullName: item.fullName })
      }
      await api.post(path + "/" + item.id, { approve, companyId: company?.id })
      return approve
    },
    onSuccess: done,
  })
  return (
    <div className="space-y-3 rounded-xl bg-muted/50 p-3 text-sm">
      <dl className="grid gap-3 sm:grid-cols-2 [overflow-wrap:anywhere]">
        {[
          ["Tên doanh nghiệp", item.companyName], ["Loại hình", item.companyType], ["Lĩnh vực", item.industry],
          ["Địa chỉ", item.address], ["Email công ty", item.companyEmail], ["Điện thoại công ty", item.companyPhone],
          ["Website", item.website], ["Nhà tuyển dụng", item.fullName], ["Giới tính", item.gender === "NAM" ? "Nam" : item.gender === "NU" ? "Nữ" : ""],
          ["Điện thoại liên hệ", item.recruiterPhone], ["Email đăng nhập", item.email],
        ].map(([label, value]) => <div key={label}><dt className="text-xs text-muted-foreground">{label}</dt><dd>{value || "—"}</dd></div>)}
      </dl>
      <p>Kiểm tra danh tính và quyền đại diện của người gửi trước khi cấp quyền HR.</p>
      {!item.companyId ? <Input aria-label="Tìm doanh nghiệp" placeholder="Tìm theo tên hoặc mã số thuế"
        disabled={decision.isPending} value={query} maxLength={100} onChange={e => { setQuery(e.target.value); choose("") }} /> : null}
      {companies.isPending ? <p>Đang tìm doanh nghiệp…</p>
        : companies.isError ? <Button variant="outline" onClick={() => companies.refetch()}>Không tải được công ty. Thử lại</Button>
        : !companies.data.length ? <p>Không tìm thấy công ty. Hãy kiểm tra tên hoặc tạo hồ sơ mới bên dưới.</p>
        : <select aria-label="Gán doanh nghiệp" value={item.companyId || choice} onChange={e => choose(e.target.value)}
            className="h-11 w-full rounded-lg border bg-background px-2" disabled={!!item.companyId || decision.isPending}>
            <option value="">Chọn doanh nghiệp đã xác minh</option>
            {companies.data.map(c => <option key={c.id} value={c.id}>{c.name} · MST {c.taxCode}</option>)}
          </select>}
      {!item.companyId && item.companyName ? (
        <details className="space-y-2">
          <summary className="cursor-pointer font-medium">Tạo công ty mới từ hồ sơ này</summary>
          <label htmlFor="new-tax">Mã số thuế đã xác minh (10 hoặc 13 chữ số)</label>
          <Input id="new-tax" value={tax} onChange={e => setTax(e.target.value)} inputMode="numeric" maxLength={13} />
          <Button variant="outline" disabled={create.isPending || create.isSuccess || decision.isPending || !/^\d{10}(\d{3})?$/.test(tax)} onClick={() => create.mutate()}>Tạo công ty</Button>
          {create.isError ? <Alert variant="destructive">{getErrorMessage(create.error)}</Alert> : null}
          {create.isSuccess ? <p role="status">Đã tạo công ty. Hãy kiểm tra lại trước khi duyệt.</p> : null}
        </details>
      ) : null}
      {decision.isError ? <Alert variant="destructive">{getErrorMessage(decision.error)} Hãy làm mới danh sách trước khi thử lại.</Alert> : null}
      <div className="flex flex-wrap gap-2">
        <Button disabled={create.isPending || !company || company.status !== "ACTIVE" || decision.isPending} onClick={() => decision.mutate(true)}>Duyệt tài khoản</Button>
        <Button variant="outline" disabled={create.isPending || decision.isPending} onClick={() => decision.mutate(false)}>Từ chối</Button>
      </div>
    </div>
  )
}
