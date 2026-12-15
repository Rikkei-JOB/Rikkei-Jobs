"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { Button } from "@/app/components/ui/button";
import { useAuthStore } from "@/hooks/use-auth-store";
import { ApiError } from "@/services/api";
import { evaluationLinkService } from "@/services/evaluation-link.service";

const unavailable = "Liên kết đánh giá không hợp lệ hoặc đã hết hạn. Vui lòng liên hệ cán bộ phụ trách để được cấp lại.";

function problem(error: unknown) {
  if (error instanceof ApiError) {
    if (error.code === "EVALUATION_ACCOUNT_MISMATCH" || error.code === "EVALUATION_EXISTING_SESSION_INVALID") {
      return { text: "Trình duyệt đang đăng nhập bằng tài khoản khác hoặc phiên đã hết hạn. Hãy chuyển tài khoản hoặc mở liên kết trong cửa sổ riêng tư.", retry: false };
    }
    if (error.status === 400 || error.status === 404 || error.status === 410) {
      return { text: unavailable, retry: false };
    }
    if (error.status === 403 || error.status === 409) {
      return { text: "Chưa thể mở phiếu đánh giá. Vui lòng liên hệ cán bộ phụ trách.", retry: false };
    }
  }
  return { text: "Chưa kết nối được hệ thống đánh giá. Vui lòng thử lại.", retry: true };
}

export function EvaluationLinkEntry({ token }: { token: string }) {
  const hasHydrated = useAuthStore((state) => state.hasHydrated);
  const signedInToken = useAuthStore((state) => state.token);
  const router = useRouter();
  const [failure, setFailure] = useState<ReturnType<typeof problem> | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    if (!hasHydrated) return;
    const controller = new AbortController();
    evaluationLinkService.redeem(token, signedInToken, controller.signal)
      .then((session) => {
        if (!controller.signal.aborted) router.replace(`/evaluate/form/${encodeURIComponent(session.evaluationId)}`);
      })
      .catch((error: unknown) => {
        if (!controller.signal.aborted) setFailure(problem(error));
      });
    return () => controller.abort();
  }, [attempt, hasHydrated, router, signedInToken, token]);

  return (
    <main className="min-h-screen bg-[var(--page-background)] px-4 py-12 sm:py-20">
      <section className="mx-auto max-w-lg space-y-4 rounded-xl border bg-card p-6">
        <h1 className="text-xl font-semibold text-[var(--heading)]">
          {failure ? "Không mở được phiếu đánh giá" : "Đang mở phiếu đánh giá"}
        </h1>
        {failure ? (
          <>
            <p role="alert" className="text-sm leading-6 text-muted-foreground">{failure.text}</p>
            {failure.retry && <Button onClick={() => { setFailure(null); setAttempt((value) => value + 1); }}>Thử lại</Button>}
          </>
        ) : <p role="status" className="text-sm text-muted-foreground">Đang kiểm tra liên kết…</p>}
      </section>
    </main>
  );
}
