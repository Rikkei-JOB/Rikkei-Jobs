"use client"

import * as React from "react"
import { Dialog } from "@base-ui/react/dialog"
import { X } from "lucide-react"
import { Input } from "@/app/components/ui/input"
import { Button } from "@/app/components/ui/button"
import { Alert } from "@/app/components/ui/alert"
import { PasswordInput } from "./password-input"
import { api, getErrorMessage } from "@/services/api"

const fields = [
  ["companyName", "Tên công ty", "text"],
  ["website", "Website", "url"],
  ["companyPhone", "Số điện thoại doanh nghiệp", "tel"],
  ["companyEmail", "Email doanh nghiệp", "email"],
  ["companyType", "Loại hình doanh nghiệp", "select"],
  ["industry", "Lĩnh vực", "select"],
  ["address", "Địa chỉ doanh nghiệp", "text"],
  ["fullName", "Họ và tên nhà tuyển dụng", "text"],
  ["gender", "Giới tính", "radio"],
  ["recruiterPhone", "Số điện thoại nhà tuyển dụng", "tel"],
  ["email", "Email nhà tuyển dụng", "email"],
  ["password", "Mật khẩu", "password"],
  ["confirmPassword", "Nhập lại mật khẩu", "password"],
] as const

const types = ["Công ty TNHH", "Công ty cổ phần", "Doanh nghiệp tư nhân", "Công ty hợp danh", "Doanh nghiệp nhà nước", "Tổ chức khác"]
const industries = ["Công nghệ thông tin", "Giáo dục và đào tạo", "Tài chính và ngân hàng", "Sản xuất", "Thương mại điện tử", "Bán lẻ", "Dịch vụ", "Marketing và truyền thông", "Y tế", "Xây dựng", "Logistics", "Khác"]
export type EmployerProfile = Record<string, string>
type Props = {
  onClose: () => void
  google?: { email: string; existing: boolean; error: string; submit: (profile: EmployerProfile, password?: string) => Promise<void> }
}

export function EmployerRegistration({ onClose, google }: Props) {
  const [busy, setBusy] = React.useState(false)
  const [errors, setErrors] = React.useState<Record<string, string>>({})
  const [failure, setFailure] = React.useState("")
  const [done, setDone] = React.useState(false)
  const visible = fields.filter(([name]) => !google || (name !== "confirmPassword" && (name !== "password" || google.existing)))

  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const form = event.currentTarget
    const data = new FormData(form)
    const values: Record<string, string> = {}
    const issues: Record<string, string> = {}
    for (const [name, label, type] of visible) {
      const raw = String(data.get(name) ?? "")
      let value = type === "password" ? raw : raw.trim()
      if (type === "tel") value = value.replace(/[\s.-]/g, "")
      if (!value && name !== "website") issues[name] = "Vui lòng nhập hoặc chọn " + label.toLowerCase()
      else if (type === "email" && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(value)) issues[name] = "Email không hợp lệ"
      else if (type === "tel" && !/^\+?\d{9,15}$/.test(value)) issues[name] = "Số điện thoại cần có 9–15 chữ số"
      else if (name === "website" && value && !/^https?:\/\/[^\s/]+(?:\/\S*)?$/.test(value)) issues[name] = "Nhập địa chỉ bắt đầu bằng https:// hoặc http://"
      else if (name === "password" && !google && (!/^(?=.*\p{L})(?=.*[0-9]).{8,}$/u.test(value) || new TextEncoder().encode(value).length > 72))
        issues[name] = "Dùng tối thiểu 8 ký tự, gồm chữ và số, tối đa 72 byte"
      else if (name === "confirmPassword" && value !== values.password) issues[name] = "Mật khẩu nhập lại không khớp"
      values[name] = value
    }
    setErrors(issues)
    setFailure("")
    const invalid = Object.keys(issues)[0]
    if (invalid) { form.querySelector<HTMLElement>(`[name="${invalid}"]`)?.focus(); return }
    const { email, password, confirmPassword, ...profile } = values
    setBusy(true)
    try {
      if (google) await google.submit(profile, password)
      else {
        await api.post("/auth/register-hr", { email, password, confirmPassword, profile })
        setDone(true)
      }
    } catch (e) { setFailure(getErrorMessage(e)) }
    finally { setBusy(false) }
  }

  function renderField([name, label, type]: typeof fields[number]) {
    const id = "employer-" + name
    const attr = { id, name, disabled: busy, required: name !== "website", "aria-invalid": Boolean(errors[name]),
      "aria-describedby": errors[name] ? id + "-error" : undefined }
    return (
      <div key={name} className={name === "address" || (google?.existing && name === "password") ? "min-w-0 sm:col-span-2" : "min-w-0"}>
        <label id={id + "-label"} htmlFor={type === "radio" ? undefined : id} className="mb-2 block text-sm font-medium">
          {google?.existing && name === "password" ? "Xác nhận mật khẩu Rikkei Jobs hiện tại" : label}
          {attr.required ? <span className="text-primary"> *</span> : null}
        </label>
        {type === "radio" ? (
          <div role="radiogroup" aria-labelledby={id + "-label"} className="flex min-h-11 items-center gap-6">
            {["Nam", "Nữ"].map((text, index) => <label key={text} className="flex items-center gap-2 text-sm">
              <input {...attr} id={index ? id + "-nu" : id} type="radio" className="size-4 accent-primary" value={index ? "NU" : "NAM"} />{text}
            </label>)}
          </div>
        ) : type === "select" ? (
          <select {...attr} defaultValue="" className="h-11 w-full rounded-lg border border-input bg-background px-3 text-sm focus-visible:ring-2 focus-visible:ring-ring">
            <option value="" disabled>{name === "industry" ? "Chọn lĩnh vực" : "Chọn loại hình"}</option>
            {(name === "industry" ? industries : types).map(item => <option key={item}>{item}</option>)}
          </select>
        ) : type === "password" ? (
          <PasswordInput {...attr} autoComplete={google ? "current-password" : "new-password"} placeholder={label} maxLength={google ? 128 : 72} />
        ) : (
          <Input {...attr} type={type} maxLength={255} readOnly={name === "email" && !!google} defaultValue={name === "email" ? google?.email : undefined}
            className="min-h-11 read-only:bg-muted" placeholder={type === "url" ? "https://example.com" : "Nhập thông tin"} />
        )}
        {errors[name] ? <p id={id + "-error"} role="alert" className="mt-1 text-xs text-destructive">{errors[name]}</p> : null}
      </div>
    )
  }

  return (
    <Dialog.Root open onOpenChange={open => { if (!open && !busy) onClose() }}>
      <Dialog.Portal>
        <Dialog.Backdrop className="fixed inset-0 z-50 bg-black/45" />
        <Dialog.Popup className="fixed left-1/2 top-1/2 z-50 max-h-[94dvh] w-[calc(100%-1.5rem)] max-w-[850px] -translate-x-1/2 -translate-y-1/2 overflow-y-auto overscroll-contain rounded-2xl border bg-background p-5 shadow-xl sm:p-7">
          <div className="flex items-start justify-between gap-3">
            <Dialog.Title className="text-xl font-bold">{done ? "Đã gửi yêu cầu đăng ký" : "Đăng ký doanh nghiệp"}</Dialog.Title>
            <Dialog.Close aria-label="Đóng" disabled={busy} className="rounded-lg p-1 hover:bg-muted"><X className="size-5" /></Dialog.Close>
          </div>
          <Dialog.Description className="mt-2 text-sm text-muted-foreground">
            {done ? "Hồ sơ đang chờ Admin hoặc cán bộ duyệt. Sau khi được duyệt, bạn có thể đăng nhập bằng email và mật khẩu đã đăng ký."
              : "Admin hoặc cán bộ sẽ xác minh hồ sơ trước khi cấp quyền truy cập. Các ô có dấu * là bắt buộc."}
          </Dialog.Description>
          {done ? <Button className="mt-5" onClick={onClose}>Quay lại đăng nhập</Button> : (
            <form onSubmit={submit} noValidate className="mt-6 space-y-6" aria-busy={busy}>
              <div>
                <h3 className="mb-4 text-lg font-semibold">Thông tin doanh nghiệp</h3>
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">{visible.slice(0, 7).map(renderField)}</div>
              </div>
              <div>
                <h3 className="mb-4 text-lg font-semibold">Thông tin nhà tuyển dụng</h3>
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">{visible.slice(7).map(renderField)}</div>
              </div>
              {failure || google?.error ? <Alert variant="destructive">{failure || google?.error}</Alert> : null}
              <Button type="submit" size="lg" className="w-full" disabled={busy}>{busy ? "Đang gửi…" : google ? "Gửi yêu cầu duyệt" : "Đăng ký"}</Button>
            </form>
          )}
        </Dialog.Popup>
      </Dialog.Portal>
    </Dialog.Root>
  )
}
