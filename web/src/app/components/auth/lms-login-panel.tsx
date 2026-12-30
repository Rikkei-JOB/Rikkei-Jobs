"use client"

import * as React from "react"
import { useRouter } from "next/navigation"
import { ChevronRight, GraduationCap, Loader2, ShieldCheck } from "lucide-react"
import { Alert } from "@/app/components/ui/alert"
import { Input } from "@/app/components/ui/input"
import { SelectMenu } from "@/app/components/ui/select-menu"
import { Button } from "@/app/components/ui/button"
import { FormField } from "@/app/components/auth/form-field"
import { PasswordInput } from "@/app/components/auth/password-input"
import { startPortal } from "@/helper/lms-portal"
import { pathAfterLogin } from "@/helper/next-path"
import { useAuthStore } from "@/hooks/use-auth-store"
import { ROLE_LABEL } from "@/config/roles"
import { env } from "@/config/env"
import type { MockLmsUser, Role } from "@/interface/auth"
import { ApiError, getErrorMessage } from "@/services/api"
import { lmsMockService, MOCK_LMS_USERS, type SamplePage, type SampleQuery } from "@/services/lms-mock.service"

/**
 * Ứng viên, mentor, cán bộ, quản trị đăng nhập qua LMS: LMS cấp vé SSO rồi chuyển về /sso-callback?ticket=...
 * Khi bật mock LMS (NEXT_PUBLIC_LMS_MOCK=true) có thêm danh sách tài khoản mẫu để đăng nhập thử;
 * nếu chưa cấu hình cổng LMS thật thì danh sách này là lối đăng nhập chính (không hiện nút bị vô hiệu).
 */
export function LmsLoginPanel() {
  const [portalError, setPortalError] = React.useState(false)
  if (env.lmsPortal) {
    return (
      <div className="space-y-4">
        <p className="text-sm leading-relaxed text-muted-foreground">
          Đăng nhập bằng tài khoản Campus LMS do Rikkei Jobs cấp. Sau khi xác thực, bạn sẽ tự động quay lại đây.
        </p>
        <Button type="button" size="lg" className="w-full" onClick={() => {
          try { startPortal() } catch { setPortalError(true) }
        }}>
          <GraduationCap aria-hidden="true" />
          Đăng nhập bằng LMS
        </Button>
        {portalError ? <Alert variant="destructive">Không mở được Campus LMS. Hãy cho phép trình duyệt lưu phiên rồi thử lại.</Alert> : null}
      </div>
    )
  }
  const hasLms = Boolean(env.lmsLoginUrl)
  return (
    <div className="space-y-4">
      <p className="text-sm leading-relaxed text-muted-foreground">
        {env.lmsMockProtected
          ? "Nhập mã LMS và mật khẩu được cấp để tiếp tục."
          : "Dành cho sinh viên, ứng viên, thực tập sinh IOC, Mentor và cán bộ. Xác thực một cửa bằng tài khoản LMS, không cần tạo mật khẩu mới."}
      </p>
      {hasLms || !env.lmsMockEnabled ? (
        <Button type="button" size="lg" className="w-full" disabled={!hasLms} onClick={() => window.location.assign(env.lmsLoginUrl)}>
          <GraduationCap aria-hidden="true" />
          Đăng nhập bằng LMS
        </Button>
      ) : null}
      {!hasLms && !env.lmsMockEnabled ? (
        <Alert>Cổng LMS chưa được cấu hình. Vui lòng liên hệ quản trị hệ thống.</Alert>
      ) : null}
      {env.lmsMockEnabled ? <MockLmsUsers /> : null}
      <p className="flex items-center justify-center gap-1.5 text-xs text-muted-foreground">
        <ShieldCheck className="size-3.5 text-[#15803d]" aria-hidden="true" />
        {env.lmsMockProtected ? "Chỉ dùng mật khẩu riêng được cấp cho cổng này." : "Thông tin đăng nhập do LMS xác thực, Rikkei Jobs không lưu mật khẩu LMS."}
      </p>
    </div>
  )
}

const ROLE_TONE: Partial<Record<Role, string>> = {
  CANDIDATE: "bg-[#fff1f2] text-[#b4232d]",
  MENTOR: "bg-[#f5f3ff] text-[#6d28d9]",
  STAFF: "bg-[#fffbeb] text-[#b45309]",
  ADMIN: "bg-[#f1f5f9] text-[#334155]",
}
const initials = (name: string) => name.trim().split(/\s+/).slice(-2).map((part) => part[0]).join("").toUpperCase()

function MockLmsUsers() {
  const router = useRouter()
  const setSession = useAuthStore((s) => s.setSession)
  const [account, setAccount] = React.useState("")
  const [password, setPassword] = React.useState("")
  const [error, setError] = React.useState<string | null>(null)
  const [pending, setPending] = React.useState<string | null>(null)

  async function signIn(lmsUserId: string) {
    setPending(lmsUserId)
    setError(null)
    try {
      if (env.lmsMockProtected) {
        const { accessToken, user } = await lmsMockService.signIn(lmsUserId, password)
        setPassword("")
        setSession(accessToken, user)
        router.replace(user.mustChangePassword ? "/change-password" : pathAfterLogin(user.role))
        return
      }
      const ticket = await lmsMockService.issueTicket(lmsUserId)
      router.push(`/sso-callback?ticket=${encodeURIComponent(ticket)}`)
    } catch (e) {
      setError(getErrorMessage(e, "Không đăng nhập được. Vui lòng thử lại."))
      setPending(null)
    }
  }

  if (env.lmsMockProtected) {
    return (
      <form className="space-y-5" onSubmit={event => {
        event.preventDefault()
        if (account.trim() && password && !pending) void signIn(account.trim())
      }}>
        <FormField label="Mã LMS" htmlFor="lms-account">
          <Input id="lms-account" className="min-h-11 border-(--control-border)" required autoComplete="username" value={account} disabled={!!pending}
            maxLength={100} onChange={event => { setAccount(event.target.value); setError(null) }} />
        </FormField>
        <FormField label="Mật khẩu được cấp" htmlFor="lms-demo-password" error={error ?? undefined}>
          <PasswordInput
            id="lms-demo-password"
            aria-invalid={!!error}
            aria-describedby={error ? "lms-demo-password-error" : undefined}
            autoComplete="off"
            value={password}
            disabled={pending !== null}
            onChange={(event) => {
              setPassword(event.target.value)
              setError(null)
            }}
          />
        </FormField>
        <Button type="submit" className="min-h-11 w-full" disabled={!account.trim() || !password || !!pending}>
          {pending ? "Đang đăng nhập…" : "Đăng nhập bằng LMS"}
        </Button>
      </form>
    )
  }

  return (
    <section aria-labelledby="mock-lms-title" className="overflow-hidden rounded-xl border border-border">
      <div className="flex items-center gap-2 border-b border-border bg-(--page-background) px-4 py-3">
        <GraduationCap className="size-4 text-heading" aria-hidden="true" />
        <h3 id="mock-lms-title" className="text-sm font-semibold text-heading">Chọn tài khoản LMS</h3>
      </div>
      {error ? <div className="p-3"><Alert variant="destructive">{error}</Alert></div> : null}
      <SamplePicker pending={pending} signIn={signIn} />
    </section>
  )
}

type LoginActions = { pending: string | null; signIn: (id: string) => Promise<void> }

function AccountList({ users, sample, pending, signIn }: LoginActions & { users: MockLmsUser[]; sample?: boolean }) {
  return (
    <ul className={sample ? "max-h-60 divide-y divide-border overflow-y-auto overscroll-contain bg-white" : "divide-y divide-border bg-white"}>
      {users.map((u) => (
        <li key={u.lmsUserId}>
          <button
            type="button"
            className="flex min-h-14 w-full items-center gap-3 px-3.5 py-2 text-left transition-colors hover:bg-[#fff8f8] focus-visible:bg-[#fff8f8] focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-[#b4232d] disabled:cursor-not-allowed disabled:opacity-60"
            disabled={pending !== null}
            onClick={() => signIn(u.lmsUserId)}
            aria-label={`Đăng nhập bằng ${u.fullName}, vai trò ${ROLE_LABEL[u.role]}${sample ? ", " + u.lmsUserId : ""}`}
          >
            <span className={`flex size-9 shrink-0 items-center justify-center rounded-full text-xs font-bold ${ROLE_TONE[u.role] ?? ""}`} aria-hidden="true">
              {initials(u.fullName)}
            </span>
            <span className="min-w-0 flex-1">
              <strong className="block text-sm font-semibold wrap-anywhere text-heading">{u.fullName}</strong>
              <span className="block text-xs wrap-anywhere text-muted-foreground">{sample ? u.lmsUserId : u.email}</span>
              {/* Màn hẹp: nhãn vai trò xuống dưới để tên không bị cắt. */}
              <span className={`mt-1 hidden rounded-full px-2 py-0.5 text-[11px] font-semibold max-[479px]:inline-block ${ROLE_TONE[u.role] ?? ""}`}>{ROLE_LABEL[u.role]}</span>
            </span>
            <span className={`shrink-0 rounded-full px-2.5 py-0.5 text-[11px] font-semibold max-[479px]:hidden ${ROLE_TONE[u.role] ?? ""}`}>{ROLE_LABEL[u.role]}</span>
            {pending === u.lmsUserId ? (
              <Loader2 className="size-4 shrink-0 animate-spin text-[#b4232d]" aria-hidden="true" />
            ) : (
              <ChevronRight className="size-4 shrink-0 text-muted-foreground" aria-hidden="true" />
            )}
          </button>
        </li>
      ))}
    </ul>
  )
}

const initialQuery: SampleQuery = { q: "", scenario: "", role: "CANDIDATE", page: 0, size: 20 }
const roleOptions = [
  { value: "", label: "Tất cả" },
  ...(["CANDIDATE", "MENTOR", "STAFF"] as const).map(value => ({ value, label: ROLE_LABEL[value] })),
]

function SamplePicker(actions: LoginActions) {
  const [query, setQuery] = React.useState(initialQuery)
  const [result, setResult] = React.useState<SamplePage | "error" | "off" | null>(null)
  const busy = !!actions.pending

  function search(changes: Partial<SampleQuery>) {
    setResult(null)
    setQuery({ ...query, page: 0, ...changes })
  }

  React.useEffect(() => {
    const abort = new AbortController()
    const timer = setTimeout(async () => {
      try {
        const response = await lmsMockService.samples(query, abort.signal)
        if (!abort.signal.aborted) setResult(response)
      } catch (error) {
        if (!abort.signal.aborted) setResult(error instanceof ApiError && error.status === 404 ? "off" : "error")
      }
    }, 200)
    return () => { clearTimeout(timer); abort.abort() }
  }, [query])

  const original = <AccountList {...actions} users={MOCK_LMS_USERS} />
  if (result === "off") return original

  return (
    <>
      <div className="grid gap-4 border-b border-border p-4 md:grid-cols-2">
        <div className="md:col-span-2">
          <FormField label="Mã LMS" htmlFor="sample-id">
            <Input type="search" id="sample-id" className="min-h-11 border-(--control-border)" maxLength={100} value={query.q}
              disabled={busy} onChange={event => search({ q: event.target.value })} />
          </FormField>
        </div>
        <FormField label="Vai trò" htmlFor="sample-role">
          <SelectMenu id="sample-role" aria-label="Vai trò" className="ui-select-trigger min-h-11 border-(--control-border) max-md:text-base"
            options={roleOptions} value={query.role} disabled={busy} onValueChange={role => search({ role })} />
        </FormField>
        <FormField label="Kịch bản" htmlFor="sample-scenario">
          <Input id="sample-scenario" className="min-h-11 border-(--control-border)" maxLength={100} value={query.scenario}
            disabled={busy} onChange={event => search({ scenario: event.target.value })} />
        </FormField>
      </div>
      {result === null ? (
        <p role="status" className="p-4 text-sm text-muted-foreground">Đang tải tài khoản…</p>
      ) : result === "error" ? (
        <div className="space-y-2 p-4">
          <Alert variant="destructive">Không tải được danh sách tài khoản mẫu.</Alert>
          <Button type="button" variant="outline" className="min-h-11" onClick={() => search({ page: query.page })}>Thử lại</Button>
        </div>
      ) : !result.items.length ? (
        <div className="p-4 text-center text-sm">
          <p role="status">Không tìm thấy tài khoản phù hợp.</p>
          <Button type="button" variant="link" className="min-h-11" onClick={() => search({ ...initialQuery, role: "" })}>Xóa bộ lọc</Button>
        </div>
      ) : (
        <>
          <AccountList {...actions} users={result.items} sample />
          <div className="flex items-center justify-between gap-2 border-t border-border p-2">
            <Button type="button" variant="outline" className="min-h-11 px-3" aria-label="Trang trước"
              disabled={busy || !query.page} onClick={() => search({ page: query.page - 1 })}>Trước</Button>
            <span role="status" className="text-sm tabular-nums" aria-label="Tài khoản mẫu đã hiển thị trên tổng số">{query.page * query.size + result.items.length} / {result.total}</span>
            <Button type="button" variant="outline" className="min-h-11 px-3" aria-label="Trang sau"
              disabled={busy || (query.page + 1) * query.size >= result.total} onClick={() => search({ page: query.page + 1 })}>Sau</Button>
          </div>
        </>
      )}
      <details className="border-t border-border">
        <summary className="cursor-pointer px-4 py-3 text-sm font-semibold text-heading">6 tài khoản ban đầu</summary>
        {original}
      </details>
    </>
  )
}
