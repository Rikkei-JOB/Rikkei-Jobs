import { cn } from "cn";

export interface ComparisonBarProps {
  measured: number;
  self: number;
  skillName: string;
  className?: string;
}

/** Kẹp tỉ lệ phần trăm vào đoạn [0, 100], không làm tròn; NaN hoặc không hữu hạn trả về 0. */
export function clampPercent(value: number): number {
  if (!Number.isFinite(value) || value <= 0) {
    return 0;
  }
  if (value >= 100) {
    return 100;
  }
  return value;
}

function formatAriaScore(value: number): string {
  const safeValue = Number.isFinite(value) ? (Object.is(value, -0) ? 0 : value) : 0;
  return safeValue.toLocaleString("vi-VN", { maximumFractionDigits: 2 });
}

/**
 * Thanh ngang thể hiện điểm đo đã xác minh (0–100) kèm vạch dọc thể hiện điểm tự đánh giá
 * đặt theo tỉ lệ phần trăm trên cùng thang đo. Chỉ dùng khi đã có điểm đo (`measured !== null`).
 */
export function ComparisonBar({
  measured,
  self,
  skillName,
  className,
}: ComparisonBarProps) {
  const measuredPercent = clampPercent(measured);
  const selfPercent = clampPercent(self);
  const ariaLabel = `${skillName}: điểm đo ${formatAriaScore(measured)}/100, tự đánh giá ${formatAriaScore(self)}/100`;

  return (
    <div className={cn("space-y-1.5 px-1.5 pt-1", className)}>
      <div role="img" aria-label={ariaLabel} className="relative">
        <div className="relative h-3 w-full rounded-full bg-muted">
          <div
            data-testid="comparison-measured-bar"
            className="h-full rounded-full bg-[var(--brand)]/80"
            style={{ width: `${measuredPercent}%` }}
          />
          <div
            data-testid="comparison-self-tick"
            className="pointer-events-none absolute -top-1 -bottom-1 w-[2px] -translate-x-1/2 rounded-full bg-[var(--heading)] ring-1 ring-[var(--surface)]"
            style={{ left: `${selfPercent}%` }}
          />
        </div>
      </div>
      <div
        aria-hidden="true"
        className="flex items-center justify-between text-xs tabular-nums text-muted-foreground"
      >
        <span>0</span>
        <span>100</span>
      </div>
    </div>
  );
}
