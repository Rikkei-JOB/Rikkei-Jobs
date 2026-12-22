"use client"

import * as React from "react"
import Script from "next/script"
import { useRouter } from "next/navigation"
import { Alert } from "@/app/components/ui/alert"
import { EmployerRegistration, type EmployerProfile } from "./employer-registration"
import { pathAfterLogin } from "@/helper/next-path"
import { useAuthStore } from "@/hooks/use-auth-store"
import { api, ApiError, getErrorMessage } from "@/services/api"
import type { LoginResult } from "@/interface/auth"

type Options = { clientId: string; nonce: string }
type GoogleButton = {
  initialize: (config: { client_id: string; nonce: string; callback: (result: { credential: string }) => void }) => void
  renderButton: (node: HTMLElement, options: { type: string; size: string; text: string; locale: string; width: number; logo_alignment: string }) => void
}

export function GoogleHrLogin() {
  const router = useRouter()
  const [config, setConfig] = React.useState<Options>()
  const [ready, setReady] = React.useState(false)
  const [failed, setFailed] = React.useState(false)
  const [error, setError] = React.useState("")
  const [profile, setProfile] = React.useState(false)
  const [email, setEmail] = React.useState("")
  const [review, setReview] = React.useState("")
  const [link, setLink] = React.useState("")
  const [pending, setPending] = React.useState(false)
  const target = React.useRef<HTMLDivElement>(null)

  React.useEffect(() => {
    const controller = new AbortController()
    api.get<Options>("/auth/google/config", { signal: controller.signal })
      .then(({ data }) => { setConfig(data) })
      .catch(() => { if (!controller.signal.aborted) setFailed(true) })
    return () => controller.abort()
  }, [])

  const signIn = React.useCallback(async (credential: string, values?: { password?: string; profile: EmployerProfile }) => {
    setPending(true)
    setReview("")
    setError("")
    try {
      const { data } = await api.post<LoginResult>("/auth/google", { credential, ...values })
      useAuthStore.getState().setSession(data.accessToken, { ...data.user, mustChangePassword: data.mustChangePassword })
      router.replace(data.mustChangePassword ? "/change-password" : pathAfterLogin(data.user.role))
    } catch (e) {
      if (e instanceof ApiError && (e.code === "GOOGLE_LINK_REQUIRED" || e.code === "GOOGLE_PROFILE_REQUIRED")) {
        setEmail((e.errors as { email?: string })?.email ?? "")
        setProfile(e.code === "GOOGLE_PROFILE_REQUIRED")
        setLink(credential)
      } else if (e instanceof ApiError && (e.code === "GOOGLE_PENDING" || e.code === "GOOGLE_REJECTED")) {
        setLink("")
        setReview(e.message)
      } else {
        if (!(e instanceof ApiError && ["INVALID_CREDENTIALS", "VALIDATION_ERROR"].includes(e.code ?? ""))) setLink("")
        setError(getErrorMessage(e))
      }
      setPending(false)
    }
  }, [router])

  React.useEffect(() => {
    if (!ready || !config?.clientId || !target.current) return
    const id = (window as Window & { google?: { accounts: { id: GoogleButton } } }).google?.accounts.id
    if (!id) return
    const node = target.current
    let active = true
    id.initialize({ client_id: config.clientId, nonce: config.nonce,
      callback: ({ credential }) => { if (active) void signIn(credential) } })
    // Keep the generic button at its native font size. Scaling the iframe also scales its label.
    let lastWidth = 0
    const render = () => {
      const width = Math.min(400, node.clientWidth)
      if (!width || width === lastWidth) return
      lastWidth = width
      node.replaceChildren()
      id.renderButton(node, {
        type: "standard", size: "medium", text: "signin_with", locale: "vi",
        width, logo_alignment: "center",
      })
    }
    const observer = new ResizeObserver(render)
    observer.observe(node)
    render()
    return () => { active = false; observer.disconnect(); node.replaceChildren() }
  }, [ready, config, signIn])

  if (!config || failed || !config.clientId) return (
    <div className="space-y-3">
      <div className="flex items-center gap-3 text-xs text-muted-foreground">
        <span className="h-px flex-1 bg-border" />hoặc<span className="h-px flex-1 bg-border" />
      </div>
      <button type="button" disabled aria-describedby="google-login-status"
        className="flex min-h-11 w-full cursor-not-allowed items-center justify-center gap-3 rounded-lg border border-[#747775] bg-white px-3 font-sans text-sm font-semibold text-[#3c4043]">
        <svg viewBox="0 0 18 18" width="18" height="18" aria-hidden="true">
          <path fill="#4285F4" d="M17.64 9.205c0-.639-.057-1.252-.164-1.841H9v3.481h4.844a4.14 4.14 0 0 1-1.796 2.716v2.258h2.909c1.702-1.567 2.683-3.875 2.683-6.614Z" />
          <path fill="#34A853" d="M9 18c2.43 0 4.468-.806 5.957-2.181l-2.909-2.258c-.806.54-1.837.859-3.048.859-2.344 0-4.329-1.583-5.036-3.71H.957v2.332A9 9 0 0 0 9 18Z" />
          <path fill="#FBBC05" d="M3.964 10.71A5.41 5.41 0 0 1 3.682 9c0-.593.102-1.17.282-1.71V4.958H.957A9 9 0 0 0 0 9c0 1.453.348 2.827.957 4.042l3.007-2.332Z" />
          <path fill="#EA4335" d="M9 3.58c1.321 0 2.508.455 3.44 1.346l2.582-2.581C13.464.89 11.426 0 9 0A9 9 0 0 0 .957 4.958L3.964 7.29C4.67 5.163 6.656 3.58 9 3.58Z" />
        </svg>
        Đăng nhập qua Google
      </button>
      <p id="google-login-status" role="status" className="text-center text-xs leading-relaxed text-muted-foreground">
        {failed ? "Không tải được Google. Bạn vẫn có thể dùng email và mật khẩu."
          : config ? "Đang chờ cấu hình Google. Vui lòng dùng email và mật khẩu." : "Đang kiểm tra kết nối Google…"}
      </p>
    </div>
  )
  return (
    <div className="space-y-3" aria-busy={pending}>
      <Script src="https://accounts.google.com/gsi/client" onReady={() => setReady(true)} onError={() => setFailed(true)} />
      <div className="flex items-center gap-3 text-xs text-muted-foreground">
        <span className="h-px flex-1 bg-border" />hoặc<span className="h-px flex-1 bg-border" />
      </div>
      <div ref={target} style={{ contain: "inline-size" }} className={link || pending ? "hidden" : "flex min-h-11 w-full min-w-0 items-center justify-center font-sans text-sm font-semibold"} />
      {pending && !link ? <p role="status">Đang xác thực Google…</p> : null}
      {review ? <p role="status" className="rounded-lg bg-muted p-3 text-sm leading-relaxed">{review}</p> : null}
      {error && !link ? <Alert variant="destructive">{error} Nếu phiên hết hạn, hãy tải lại trang.</Alert> : null}
      {link ? <EmployerRegistration
        onClose={() => { setLink(""); setError("") }}
        google={{ email, existing: !profile, error, submit: (details, password) => signIn(link, { profile: details, password }) }}
      /> : null}
    </div>
  )
}
