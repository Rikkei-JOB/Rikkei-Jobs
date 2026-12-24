import { cn } from "cn";

interface ReadinessCircleProps {
  current: number | null;
  atStart: number;
}

const RADIUS = 42;
const CIRCUMFERENCE = 2 * Math.PI * RADIUS;

function clamp(value: number) {
  return Number.isFinite(value) ? Math.min(100, Math.max(0, Math.round(value))) : 0;
}

function strokeColor(score: number) {
  if (score < 50) return "stroke-red-500";
  if (score < 80) return "stroke-amber-500";
  return "stroke-emerald-500";
}

/** Vòng tròn thể hiện mức sẵn sàng hiện tại, kèm mức lúc tạo lộ trình. */
export function ReadinessCircle({ current, atStart }: ReadinessCircleProps) {
  const hasCurrent = current !== null;
  const n = hasCurrent ? clamp(current) : 0;
  const start = clamp(atStart);
  const offset = CIRCUMFERENCE * (1 - n / 100);

  return (
    <div className="flex items-center gap-4">
      <div
        role="img"
        aria-label={hasCurrent ? `Mức sẵn sàng ${n}%` : "Chưa tính được mức sẵn sàng"}
        className="relative size-28 shrink-0"
      >
        <svg viewBox="0 0 100 100" className="size-full -rotate-90" aria-hidden="true">
          <circle cx="50" cy="50" r={RADIUS} fill="none" strokeWidth="10" className="stroke-muted" />
          {hasCurrent ? (
            <circle
              cx="50"
              cy="50"
              r={RADIUS}
              fill="none"
              strokeWidth="10"
              strokeLinecap="round"
              strokeDasharray={CIRCUMFERENCE}
              strokeDashoffset={offset}
              className={cn(strokeColor(n))}
            />
          ) : null}
        </svg>
        <span className="absolute inset-0 flex items-center justify-center text-xl font-bold tabular-nums text-foreground">
          {hasCurrent ? `${n}%` : "—"}
        </span>
      </div>
      <div className="space-y-0.5 text-sm">
        <p className="font-medium text-foreground">Mức sẵn sàng</p>
        <p className="text-xs text-muted-foreground">lúc tạo: {start}%</p>
        {hasCurrent ? null : (
          <p className="text-xs text-muted-foreground">Chưa tính được mức hiện tại</p>
        )}
      </div>
    </div>
  );
}
