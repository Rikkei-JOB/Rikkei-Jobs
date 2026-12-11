"use client";

import Link from "next/link";
import { ComparisonRow } from "@/app/components/skill-comparison/comparison-row";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { useSkillComparison } from "@/hooks/use-skill-comparison";
import { getErrorMessage } from "@/services/api";

const SELF_ASSESSMENT_PATH = "/candidate/self-assessment";

/** Màn so sánh điểm tự đánh giá với điểm đo đã xác minh theo 4 trạng thái: đang tải, lỗi, rỗng và danh sách (DG-02). */
export function SkillComparisonView() {
  const { data, error, isPending, isError, refetch } = useSkillComparison();

  if (isPending) {
    return (
      <p
        role="status"
        className="rounded-xl border border-[var(--surface-border)] bg-[var(--surface)] p-6 text-sm text-[var(--text-muted)]"
      >
        Đang tải so sánh năng lực…
      </p>
    );
  }

  if (isError) {
    return (
      <Alert
        variant="destructive"
        className="flex flex-wrap items-center justify-between gap-3"
      >
        <span>{getErrorMessage(error)}</span>
        <Button
          type="button"
          variant="outline"
          size="sm"
          onClick={() => void refetch()}
        >
          Thử lại
        </Button>
      </Alert>
    );
  }

  if (data.length === 0) {
    return (
      <div
        role="status"
        data-testid="comparison-empty"
        className="space-y-4 rounded-xl border border-[var(--surface-border)] bg-[var(--surface)] p-6 shadow-[0_2px_8px_rgb(15_23_42/0.04)]"
      >
        <p className="text-sm leading-relaxed text-[var(--body)]">
          Bạn chưa tự đánh giá kỹ năng nào nên chưa có gì để so sánh.
        </p>
        <div>
          <Button
            size="lg"
            render={<Link href={SELF_ASSESSMENT_PATH} />}
            nativeButton={false}
          >
            Tự đánh giá ngay
          </Button>
        </div>
      </div>
    );
  }

  return (
    <section className="space-y-4">
      <div
        data-testid="comparison-legend"
        className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 rounded-xl border border-[var(--surface-border)] bg-[var(--surface)] px-4 py-3 text-sm text-[var(--body)] shadow-[0_2px_8px_rgb(15_23_42/0.04)] md:px-6"
      >
        <div className="flex items-center gap-2.5">
          <span
            aria-hidden="true"
            className="relative inline-flex h-2.5 w-8 shrink-0 items-center rounded-full bg-muted"
          >
            <span className="h-full w-5 rounded-full bg-[var(--brand)]/80" />
            <span className="absolute -top-1 -bottom-1 left-6 w-[2px] rounded-full bg-[var(--heading)] ring-1 ring-[var(--surface)]" />
          </span>
          <span>
            Thanh là điểm đo đã xác minh, vạch đứng là điểm bạn tự đánh giá.
          </span>
        </div>
        <Link
          href={SELF_ASSESSMENT_PATH}
          className="font-semibold text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
        >
          Tự đánh giá lại
        </Link>
      </div>

      <ul role="list" className="space-y-3">
        {data.map((item) => (
          <ComparisonRow key={item.skill.id} item={item} />
        ))}
      </ul>
    </section>
  );
}
