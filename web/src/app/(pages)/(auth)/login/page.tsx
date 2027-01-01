"use client"

import { Suspense } from "react"
import { usePathname, useRouter, useSearchParams } from "next/navigation"
import { HrLoginForm } from "@/app/components/auth/hr-login-form"
import { LmsLoginPanel } from "@/app/components/auth/lms-login-panel"
import { LoginShowcase } from "@/app/components/auth/login-showcase"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/app/components/ui/tabs"
import { useRedirectIfAuthenticated } from "@/hooks/use-auth-guard"

type LoginTab = "lms" | "hr"

export default function LoginPage() {
  useRedirectIfAuthenticated()

  return (
    <div className="login-page grid w-full grid-cols-[minmax(0,400px)] items-center justify-center gap-6 lg:grid-cols-[minmax(0,600px)_400px] lg:gap-16 xl:gap-24">
      <section
        aria-labelledby="login-title"
        className="rounded-2xl border border-border bg-card p-6 shadow-sm sm:p-8 lg:order-last"
      >
        <h1 id="login-title" className="mb-6 text-2xl font-bold tracking-tight text-heading sm:text-3xl">
          Đăng nhập
        </h1>
        <Suspense fallback={<LoginTabs tab="lms" />}>
          <LoginTabsFromUrl />
        </Suspense>
      </section>
      <LoginShowcase />
    </div>
  )
}

/** Tab mở theo ?tab=hr (liên kết "Đăng nhập doanh nghiệp"), đổi tab cập nhật URL để tải lại vẫn giữ. */
function LoginTabsFromUrl() {
  const params = useSearchParams()
  const router = useRouter()
  const pathname = usePathname()
  const tab: LoginTab = params.get("tab") === "hr" ? "hr" : "lms"
  return (
    <LoginTabs
      tab={tab}
      onChange={(next) => {
        const query = new URLSearchParams(params)
        if (next === "hr") query.set("tab", "hr")
        else query.delete("tab")
        router.replace(query.size ? `${pathname}?${query}` : pathname, { scroll: false })
      }}
    />
  )
}

function LoginTabs({ tab, onChange }: { tab: LoginTab; onChange?: (tab: LoginTab) => void }) {
  return (
    <Tabs value={tab} onValueChange={(value) => onChange?.(value as LoginTab)}>
      <TabsList aria-label="Cách đăng nhập" className="rounded-lg">
        <TabsTrigger value="lms" className="min-h-11 px-1">Qua LMS</TabsTrigger>
        <TabsTrigger value="hr" className="min-h-11 px-1">Doanh nghiệp</TabsTrigger>
      </TabsList>
      <TabsContent value="lms">
        <LmsLoginPanel />
      </TabsContent>
      <TabsContent value="hr">
        <HrLoginForm />
      </TabsContent>
    </Tabs>
  )
}
