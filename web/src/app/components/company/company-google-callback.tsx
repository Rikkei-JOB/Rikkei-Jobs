"use client";
import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import { Alert } from "@/app/components/ui/alert";
import { useAuthStore } from "@/hooks/use-auth-store";
import { googleMeetService, GOOGLE_BROWSER_ATTEMPT } from "@/services/google-meet.service";
import { getErrorMessage } from "@/services/api";
import type { GoogleBrowserAttempt } from "@/interface/google-meet";
export function CompanyGoogleCallback() {
  const once = useRef(false);
  const [outcome, setOutcome] = useState<{ ok: boolean; message: string } | null>(null);
  useEffect(() => {
    if (once.current) return;
    once.current = true;
    const params = new URLSearchParams(window.location.search);
    window.history.replaceState(null, "", window.location.pathname);
    const saved = sessionStorage.getItem(GOOGLE_BROWSER_ATTEMPT);
    sessionStorage.removeItem(GOOGLE_BROWSER_ATTEMPT);
    const session = useAuthStore.getState();
    async function finish() {
      await Promise.resolve();
      try {
        if (params.has("error")) throw new Error("Bạn chưa cấp quyền Google. Kết nối trước đó được giữ nguyên.");
        const code = params.get("code"), state = params.get("state");
        const attempt: GoogleBrowserAttempt | null = saved ? JSON.parse(saved) : null;
        if (!code || !state || params.getAll("code").length !== 1 || params.getAll("state").length !== 1 || !attempt || attempt.state !== state
          || !session.token || session.user?.role !== "HR" || session.user.id !== attempt.actorId || session.user.companyId !== attempt.companyId
          || !(new Date(attempt.expiresAt).getTime() > Date.now())) throw new Error("Phiên cấp quyền không hợp lệ hoặc đã hết hạn. Vui lòng bắt đầu kết nối lại.");
        await googleMeetService.complete(code, state);
        if (useAuthStore.getState().token !== session.token) throw new Error("Phiên đăng nhập đã thay đổi. Vui lòng tải lại kết nối.");
        setOutcome({ ok: true, message: "Đã kết nối Google cho công ty." });
      } catch (cause) { setOutcome({ ok: false, message: cause instanceof Error ? cause.message : getErrorMessage(cause) }); }
    }
    void finish();
  }, []);
  return <section className="mx-auto max-w-2xl space-y-5 rounded-2xl border bg-white p-6">
    <h1 className="text-2xl font-semibold">Kết nối Google</h1>
    {!outcome ? <p role="status">Đang hoàn tất cấp quyền…</p> : outcome.ok ? <p role="status">{outcome.message}</p> : <Alert role="alert" variant="destructive">{outcome.message}</Alert>}
    <Link href="/hr/company/google" className="text-primary underline">Về kết nối Google doanh nghiệp</Link>
  </section>;
}
