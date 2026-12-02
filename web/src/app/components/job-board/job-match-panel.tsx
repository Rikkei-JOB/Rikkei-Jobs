"use client";

import Link from "next/link";
import { Button } from "@/app/components/ui/button";
import { MatchScoreCard } from "@/app/components/match/match-score-card";
import { useAuthStore } from "@/hooks/use-auth-store";
import { useMyJobMatch } from "@/hooks/use-job-match";

/**
 * Khối mức phù hợp ở chi tiết JD: ứng viên lấy điểm từ `GET /jobs/{id}/match/me` (DN-06) qua `useMyJobMatch`,
 * khách thấy lời mời đăng nhập, các vai trò khác ẩn. Lỗi 503 do `MatchScoreCard` hiển thị kèm nút "Thử lại"
 * và không làm hỏng phần còn lại của trang. Ứng viên còn có nút "Phân tích so với JD này" dẫn tới
 * `/candidate/gap-analysis?jobId=...`.
 */
export function JobMatchPanel({ jobId }: { jobId: string }) {
  const hydrated = useAuthStore((s) => s.hasHydrated);
  const role = useAuthStore((s) => s.user?.role);
  const candidate = role === "CANDIDATE";
  const match = useMyJobMatch(candidate ? jobId : undefined);

  if (!hydrated) return null;

  if (role === undefined) {
    return (
      <section className="jb-detail-block jb-fit-panel" aria-label="Mức phù hợp">
        <h2>Mức phù hợp</h2>
        <p className="jb-fit-note">
          Đăng nhập để xem mức phù hợp của hồ sơ với tin này. <Link href="/login">Đăng nhập</Link>
        </p>
      </section>
    );
  }

  if (!candidate) return null;

  return (
    <section className="jb-detail-block jb-fit-panel" aria-label="Mức phù hợp">
      <h2>Mức phù hợp với hồ sơ của bạn</h2>
      <MatchScoreCard match={match.data} isLoading={match.isPending} error={match.error} onRetry={() => match.refetch()} />
      <Button
        variant="outline"
        size="lg"
        className="mt-3 w-full sm:w-auto"
        render={<Link href={`/candidate/gap-analysis?jobId=${encodeURIComponent(jobId)}`} />}
        nativeButton={false}
      >
        Phân tích so với JD này
      </Button>
    </section>
  );
}
