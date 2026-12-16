"use client";

import Link from "next/link";
import { RefreshCw, Target } from "lucide-react";
import { Button, buttonVariants } from "@/app/components/ui/button";
import { BADGE, META, SECONDARY_CTA } from "@/app/components/profile/display";
import { useComposite } from "@/hooks/use-skill-profile";
import { LEVEL_CONFIG } from "./skill-profile";

const GAP_ANALYSIS_PATH = "/candidate/gap-analysis";
const SECTION_LABEL = "Chỉ số năng lực chung";

/** Khối nổi bật đầu hồ sơ kỹ năng: chỉ số năng lực chung theo vị trí mục tiêu và các trạng thái đặc biệt. */
export function CompositeIndexCard({ userId, isOwner }: { userId?: string; isOwner: boolean }) {
  const { data, isLoading, isError, isFetching, refetch } = useComposite(userId);

  if (isLoading) {
    return (
      <section aria-label={SECTION_LABEL} aria-busy="true"
        className="min-h-[124px] animate-pulse rounded-xl border border-[#E2E8F0] bg-[#F6F7FA] p-4 md:p-5">
        <div className="h-3.5 w-40 rounded bg-slate-200" />
        <div className="mt-3 h-9 w-36 rounded bg-slate-200" />
        <div className="mt-3 h-1.5 w-full rounded-full bg-slate-200" />
        <div className="mt-2.5 h-3 w-2/3 rounded bg-slate-200" />
      </section>
    );
  }

  if (!data || typeof data !== "object" || Array.isArray(data) || (isError && !data.unavailable)) {
    return null;
  }

  if (data.unavailable === true) {
    return (
      <section aria-label={SECTION_LABEL}
        className="flex flex-col gap-3 rounded-xl border border-[#E2E8F0] bg-[#F6F7FA] p-4 sm:flex-row sm:items-center sm:justify-between md:p-5">
        <p className="text-sm text-[#334155]">Chưa tính được chỉ số chung lúc này</p>
        <Button type="button" variant="outline" disabled={isFetching} onClick={() => void refetch()}
          className={`self-start sm:self-auto ${SECONDARY_CTA}`}>
          <RefreshCw className={isFetching ? "animate-spin" : ""} aria-hidden />
          Thử lại
        </Button>
      </section>
    );
  }

  if (data.reason === "NO_TARGET" || data.reason === "JOB_TARGET" || data.reason === "NO_SKILLS") {
    const message = data.reason === "NO_TARGET"
      ? (isOwner ? "Chọn một vị trí mục tiêu để xem chỉ số năng lực chung" : "Ứng viên chưa chọn vị trí mục tiêu")
      : data.reason === "JOB_TARGET"
        ? (isOwner
          ? "Mục tiêu hiện tại là một tin tuyển dụng nên chưa có chỉ số chung. Chọn một vị trí mục tiêu để xem"
          : "Mục tiêu hiện tại là một tin tuyển dụng nên chưa có chỉ số chung.")
        : "Vị trí mục tiêu chưa có kỹ năng để tính";
    const showTargetCta = isOwner && (data.reason === "NO_TARGET" || data.reason === "JOB_TARGET");

    return (
      <section aria-label={SECTION_LABEL}
        className="flex flex-col gap-3 rounded-xl border border-dashed border-[#E2E8F0] bg-[#F6F7FA] p-4 sm:flex-row sm:items-center sm:justify-between md:p-5">
        <div className="space-y-1">
          <h3 className="text-sm font-semibold text-heading">{SECTION_LABEL}</h3>
          {data.reason === "NO_SKILLS" && data.targetName ? (
            <p className="break-words text-sm font-medium text-[#334155]">Vị trí mục tiêu: {data.targetName}</p>
          ) : null}
          <p className="text-sm text-[#334155]">{message}</p>
        </div>
        {showTargetCta ? (
          <Link href={GAP_ANALYSIS_PATH}
            className={buttonVariants({ variant: "outline", className: `self-start sm:self-auto ${SECONDARY_CTA}` })}>
            <Target aria-hidden />
            Chọn vị trí mục tiêu
          </Link>
        ) : null}
      </section>
    );
  }

  if (typeof data.score !== "number" || !Number.isFinite(data.score)) return null;

  const levelInfo = data.level ? LEVEL_CONFIG[data.level] : null;
  const clampedScore = Math.min(100, Math.max(0, data.score));
  const scoreFixed = data.score.toFixed(1);
  const scoreSpoken = scoreFixed.replace(".", ",");
  const scoreAriaLabel = levelInfo
    ? `Chỉ số năng lực chung ${scoreSpoken} trên 100, bậc ${levelInfo.label}`
    : `Chỉ số năng lực chung ${scoreSpoken} trên 100`;

  return (
    <section aria-label={SECTION_LABEL}
      className="space-y-2.5 rounded-xl border border-[#E2E8F0] border-l-4 border-l-[#B4232D] bg-white p-4 shadow-[0_2px_8px_rgb(15_23_42/0.04)] md:p-5">
      <h3 className="text-sm font-semibold text-heading">{SECTION_LABEL}</h3>
      <div className="flex flex-wrap items-center gap-2.5">
        <div role="group" aria-label={scoreAriaLabel}
          className="text-3xl leading-9 font-bold tabular-nums text-heading sm:text-4xl sm:leading-10">
          {scoreFixed}
          <span className="ml-1 text-base font-medium text-[#64748B]">/100</span>
        </div>
        {levelInfo ? <span className={`${BADGE} border ${levelInfo.badgeClass}`}>{levelInfo.label}</span> : null}
      </div>
      <p className="break-words text-sm font-medium text-[#334155]">Vị trí mục tiêu: {data.targetName ?? "—"}</p>
      <div role="progressbar" aria-label="Tiến độ chỉ số năng lực chung"
        aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(clampedScore)}
        className="h-1.5 w-full overflow-hidden rounded-full bg-[#E2E8F0]">
        <div className={`h-full rounded-full transition-all duration-300 ${levelInfo?.barClass ?? "bg-[#B4232D]"}`}
          style={{ width: `${clampedScore}%` }} />
      </div>
      <p className={META}>Trung bình điểm xác thực các kỹ năng của vị trí; kỹ năng chưa có điểm tính là 0</p>
    </section>
  );
}
