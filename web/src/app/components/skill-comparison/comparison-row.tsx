import { cn } from "cn";

import { ComparisonBar } from "@/app/components/skill-comparison/comparison-bar";
import { COMPARISON_FLAG_LABEL } from "@/config/skill-comparison-flag";
import type { SkillComparisonItem } from "@/interface/skill-comparison";

export interface ComparisonRowProps {
  item: SkillComparisonItem;
}

/** Định dạng điểm số theo chuẩn tiếng Việt (tối đa 2 chữ số thập phân; 0 hiển thị là "0"). */
export function formatScore(value: number): string {
  const normalized = Object.is(value, -0) ? 0 : value;
  return normalized.toLocaleString("vi-VN", { maximumFractionDigits: 2 });
}

/** Định dạng độ lệch có dấu (+ cho số dương, dấu trừ Unicode U+2212 cho số âm, "0" khi bằng 0). */
export function formatGap(value: number): string {
  if (value === 0 || Number.isNaN(value)) {
    return "0";
  }
  if (value > 0) {
    return `+${formatScore(value)}`;
  }
  return `\u2212${formatScore(Math.abs(value))}`;
}

/**
 * Một dòng so sánh kỹ năng gồm tên kỹ năng, nhãn độ lệch (khi OVER/UNDER),
 * các số liệu điểm và thanh so sánh (hoặc ghi chú khi chưa có điểm đo).
 */
export function ComparisonRow({ item }: ComparisonRowProps) {
  const flagBadge =
    item.flag === "OVER" || item.flag === "UNDER"
      ? COMPARISON_FLAG_LABEL[item.flag]
      : null;

  return (
    <li
      data-testid={`comparison-row-${item.skill.code}`}
      className="space-y-3 rounded-xl border border-[var(--surface-border)] bg-[var(--surface)] p-4 shadow-[0_2px_8px_rgb(15_23_42/0.04)] md:p-6"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="min-w-0 text-base font-semibold text-[var(--heading)] break-words">
          {item.skill.name}
        </span>
        {flagBadge !== null ? (
          <span
            data-testid="comparison-flag"
            className={cn(
              "inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold",
              flagBadge.className,
            )}
          >
            {flagBadge.label}
          </span>
        ) : null}
      </div>

      {item.measured !== null ? (
        <>
          <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm tabular-nums text-[var(--body)]">
            <span>{`Tự đánh giá: ${formatScore(item.self)}`}</span>
            <span>{`Điểm đo: ${formatScore(item.measured)}`}</span>
            {item.gap !== null ? (
              <span>{`Lệch: ${formatGap(item.gap)}`}</span>
            ) : null}
          </div>
          <ComparisonBar
            measured={item.measured}
            self={item.self}
            skillName={item.skill.name}
          />
        </>
      ) : (
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 text-sm tabular-nums text-[var(--body)]">
          <span>{`Tự đánh giá: ${formatScore(item.self)}`}</span>
          <p
            data-testid="comparison-no-data"
            className="text-sm text-muted-foreground"
          >
            Chưa có dữ liệu đo
          </p>
        </div>
      )}
    </li>
  );
}
