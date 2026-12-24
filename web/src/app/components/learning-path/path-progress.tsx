interface PathProgressProps {
  done: number;
  total: number;
  percent: number;
}

/** Thanh tiến độ của lộ trình học: số bước đã xong trên tổng số bước. */
export function PathProgress({ done, total, percent }: PathProgressProps) {
  const n = Number.isFinite(percent) ? Math.min(100, Math.max(0, Math.round(percent))) : 0;

  return (
    <div className="space-y-1.5">
      <p className="text-sm font-medium text-foreground">
        Tiến độ lộ trình {done}/{total} bước ({percent}%)
      </p>
      <div
        role="progressbar"
        aria-label="Tiến độ lộ trình"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
        className="h-2.5 w-full overflow-hidden rounded-full bg-muted"
      >
        <div className="h-full rounded-full bg-primary" style={{ width: `${n}%` }} />
      </div>
    </div>
  );
}
