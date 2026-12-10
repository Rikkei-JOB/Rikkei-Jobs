"use client";
import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import { Alert } from "@/app/components/ui/alert";
import { useAuthStore } from "@/hooks/use-auth-store";
import { googleMeetService, GOOGLE_BROWSER_ATTEMPT } from "@/services/google-meet.service";
import { getErrorMessage } from "@/services/api";
import type { GoogleBrowserAttempt } from "@/interface/google-meet";

export function CompanyGoogleCallback() {
  const captured = useRef<{ params: URLSearchParams; saved: string | null } | null>(null);
  const processed = useRef(false);
  const mounted = useRef(false);
  const [scrubbed, setScrubbed] = useState(false);
  const hydrated = useAuthStore(s => s.hasHydrated);
  const role = useAuthStore(s => s.user?.role);
  const [outcome, setOutcome] = useState<{ ok: boolean; message: string } | null>(null);

  // This route deliberately lives outside the role-gated app layout.
  // Always scrub/consume browser state, including wrong-role and signed-out callbacks.
  useEffect(() => {
    mounted.current = true;
    if (!captured.current) {
      captured.current = { params: new URLSearchParams(window.location.search), saved: sessionStorage.getItem(GOOGLE_BROWSER_ATTEMPT) };
      window.history.replaceState(null, "", window.location.pathname);
      sessionStorage.removeItem(GOOGLE_BROWSER_ATTEMPT);
      queueMicrotask(() => setScrubbed(true));
    }
    return () => { mounted.current = false; };
  }, []);

  useEffect(() => {
    if (!scrubbed || !hydrated || processed.current || !captured.current) return;
    processed.current = true;
    const { params, saved } = captured.current;
    async function finish() {
      await Promise.resolve();
      if (!mounted.current) return;
      const session = useAuthStore.getState();
      try {
        if (!session.token || session.user?.role !== "HR") throw new Error("Vui lòng đăng nhập bằng đúng tài khoản HR đã bắt đầu cấp quyền và kết nối lại.");
        if (params.has("error")) throw new Error("Bạn chưa cấp quyền Google. Kết nối trước đó được giữ nguyên.");
        const code = params.get("code"), state = params.get("state");
        const attempt: GoogleBrowserAttempt | null = saved ? JSON.parse(saved) : null;
        if (!code || !state || params.getAll("code").length !== 1 || params.getAll("state").length !== 1 || !attempt || attempt.state !== state
          || session.user.id !== attempt.actorId || session.user.companyId !== attempt.companyId
          || !(new Date(attempt.expiresAt).getTime() > Date.now())) throw new Error("Phiên cấp quyền không hợp lệ hoặc đã hết hạn. Vui lòng bắt đầu kết nối lại.");
        params.delete("code");
        await googleMeetService.complete(code, state);
        if (!mounted.current) return;
        if (useAuthStore.getState().token !== session.token) throw new Error("Phiên đăng nhập đã thay đổi. Vui lòng tải lại kết nối.");
        setOutcome({ ok: true, message: "Đã kết nối Google cho công ty." });
      } catch (cause) {
        if (mounted.current) setOutcome({ ok: false, message: cause instanceof Error ? cause.message : getErrorMessage(cause) });
      } finally { params.delete("code"); }
    }
    void finish();
  }, [scrubbed, hydrated]);

  return <main className="mx-auto w-full max-w-3xl px-4 py-10"><section className="space-y-5 rounded-2xl border bg-white p-6">
    <h1 className="text-2xl font-semibold">Kết nối Google</h1>
    {!outcome ? <p role="status">Đang hoàn tất cấp quyền…</p> : outcome.ok ? <p role="status">{outcome.message}</p> : <Alert role="alert" variant="destructive">{outcome.message}</Alert>}
    <Link href={role === "HR" ? "/hr/company/google" : "/"} className="text-primary underline">
      {role === "HR" ? "Về kết nối Google doanh nghiệp" : "Về trang chủ để đăng nhập đúng tài khoản"}
    </Link>
  </section></main>;
}
