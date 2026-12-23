"use client";
import type { InternshipDetail } from "@/interface/internship-detail";
export function weekLabel(value: string) {
  const [y, m, d] = value.split("-");
  return `${d}/${m}/${y}`;
}
export function WeeklyAcceptedChart({
  weeks,
}: {
  weeks: InternshipDetail["weeklyAcceptedTasks"];
}) {
  if (!weeks.length)
    return (
      <p className="text-sm text-muted-foreground">Chưa có dữ liệu tuần.</p>
    );
  const max = Math.max(...weeks.map((w) => w.acceptedTaskCount));
  const compact = weeks.length <= 3;
  const width = compact ? weeks.length * 68 + 16 : Math.max(480, weeks.length * 56);
  const height = compact ? 144 : 220;
  const baseline = compact ? 108 : 170;
  const step = (width - 16) / weeks.length;
  const barWidth = compact ? 36 : step - 14;
  return (
    <section
      aria-label="Thống kê task nghiệm thu theo tuần"
      className="space-y-4"
    >
      <h3 className="text-lg font-semibold text-heading">
        Task nghiệm thu theo tuần
      </h3>
      {max === 0 ? (
        <p className="rounded-xl border border-border bg-card p-4 text-sm text-muted-foreground">
          Chưa có task được nghiệm thu trong các sprint này.
        </p>
      ) : <div
        className="min-w-0 overflow-x-auto rounded-xl border border-border bg-card p-4"
        tabIndex={compact ? undefined : 0}
        aria-label={compact ? undefined : "Biểu đồ có thể cuộn ngang"}
      >
        <svg
          viewBox={`0 0 ${width} ${height}`}
          width={width}
          height={height}
          style={{ minWidth: compact ? undefined : width }}
          className={compact ? "mx-auto block max-w-full text-primary" : "block w-full text-primary"}
          role="img"
          aria-label="Task nghiệm thu theo tuần"
        >
          <line
            x1="8"
            y1={baseline}
            x2={width - 8}
            y2={baseline}
            stroke="currentColor"
            opacity=".25"
          />
          {weeks.map((w, i) => {
            const center = 8 + (i + 0.5) * step;
            const barHeight = (w.acceptedTaskCount / max) * (compact ? 82 : 130);
            return (
              <g key={w.weekStart}>
                <rect
                  x={center - barWidth / 2}
                  y={baseline - barHeight}
                  width={barWidth}
                  height={barHeight}
                  rx="4"
                  fill="currentColor"
                >
                  <title>{`Sprint ${i + 1} (${weekLabel(w.weekStart)}): ${w.acceptedTaskCount} task`}</title>
                </rect>
                <text
                  x={center}
                  y={baseline - barHeight - 10}
                  textAnchor="middle"
                  fill="var(--heading)"
                  fontSize="12"
                >
                  {w.acceptedTaskCount}
                </text>
                <text
                  x={center}
                  y={baseline + 24}
                  textAnchor="middle"
                  fill="var(--text-muted)"
                  fontSize="11"
                >
                  Sprint {i + 1}
                </text>
              </g>
            );
          })}
        </svg>
      </div>}
      <details className="text-sm" open={max === 0 || undefined}>
        <summary className="cursor-pointer font-medium text-primary">
          Xem số liệu theo tuần
        </summary>
        <table className="mt-3 w-full text-left">
          <caption className="sr-only">Số task nghiệm thu theo tuần</caption>
          <thead>
            <tr>
              <th scope="col" className="p-2">Sprint</th>
              <th scope="col" className="p-2">
                Tuần bắt đầu
              </th>
              <th scope="col" className="p-2 text-right">
                Task nghiệm thu
              </th>
            </tr>
          </thead>
          <tbody>
            {weeks.map((w, i) => (
              <tr key={w.weekStart} className="border-t border-border">
                <th scope="row" className="p-2 font-normal">Sprint {i + 1}</th>
                <td className="p-2">{weekLabel(w.weekStart)}</td>
                <td className="p-2 text-right">{w.acceptedTaskCount}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </section>
  );
}
