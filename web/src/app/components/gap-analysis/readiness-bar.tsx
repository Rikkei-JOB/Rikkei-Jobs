import { cn } from "cn";

interface ReadinessBarProps {
  value: number;
}

function barColor(score: number) {
  if (score < 50) return "bg-red-500";
  if (score < 80) return "bg-amber-500";
  return "bg-emerald-500";
}

/** Thanh tiến độ thể hiện mức sẵn sàng (%) của ứng viên so với mục tiêu. */
export function ReadinessBar({ value }: ReadinessBarProps) {
  const n = Number.isFinite(value) ? Math.min(100, Math.max(0, Math.round(value))) : 0;

  return (
    <div className="space-y-1.5">
      <div className="flex items-center justify-between gap-2 text-sm">
        <span className="font-medium text-foreground">Mức sẵn sàng</span>
        <span className="font-bold tabular-nums text-foreground">{n}%</span>
      </div>
      <div
        role="progressbar"
        aria-label="Mức sẵn sàng"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={n}
        className="h-2.5 w-full overflow-hidden rounded-full bg-muted"
      >
        <div
          className={cn("h-full rounded-full", barColor(n))}
          style={{ width: `${n}%` }}
        />
      </div>
      <p className="text-xs text-muted-foreground">
        Tỷ lệ kỹ năng của mục tiêu mà bạn đã đạt, tính từ điểm đã xác minh.
      </p>
    </div>
  );
}
