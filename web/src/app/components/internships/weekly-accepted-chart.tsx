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
  const max = Math.max(1, ...weeks.map((w) => w.acceptedTaskCount));
  const width = Math.max(480, weeks.length * 56);
  const step = (width - 40) / weeks.length;
  return (
    <section
      aria-label="Thống kê task nghiệm thu theo tuần"
      className="space-y-4"
    >
      <h3 className="text-lg font-semibold text-heading">
        Task nghiệm thu theo tuần
      </h3>
      <div
        className="overflow-x-auto rounded-xl border border-border p-4"
        tabIndex={0}
        aria-label="Biểu đồ có thể cuộn ngang"
      >
        <svg
          viewBox={`0 0 ${width} 220`}
          style={{ minWidth: width }}
          className="h-56 w-full text-primary"
          role="img"
          aria-label="Task nghiệm thu theo tuần"
        >
          <line
            x1="20"
            y1="170"
            x2={width - 10}
            y2="170"
            stroke="currentColor"
            opacity=".25"
          />
          {weeks.map((w, i) => {
            const x = 25 + i * step,
              h = (w.acceptedTaskCount / max) * 130;
            return (
              <g key={w.weekStart}>
                <rect
                  x={x}
                  y={170 - h}
                  width={Math.max(8, step - 14)}
                  height={h}
                  rx="4"
                  fill="currentColor"
                >
                  <title>{`Tuần ${weekLabel(w.weekStart)}: ${w.acceptedTaskCount} task`}</title>
                </rect>
                <text
                  x={x + (step - 14) / 2}
                  y={160 - h}
                  textAnchor="middle"
                  fill="var(--heading)"
                  fontSize="12"
                >
                  {w.acceptedTaskCount}
                </text>
                <text
                  x={x + (step - 14) / 2}
                  y="194"
                  textAnchor="middle"
                  fill="var(--text-muted)"
                  fontSize="11"
                >
                  {weekLabel(w.weekStart).slice(0, 5)}
                </text>
              </g>
            );
          })}
        </svg>
      </div>
      <details className="text-sm">
        <summary className="cursor-pointer font-medium text-primary">
          Xem số liệu theo tuần
        </summary>
        <table className="mt-3 w-full text-left">
          <caption className="sr-only">Số task nghiệm thu theo tuần</caption>
          <thead>
            <tr>
              <th scope="col" className="p-2">
                Tuần bắt đầu
              </th>
              <th scope="col" className="p-2 text-right">
                Task nghiệm thu
              </th>
            </tr>
          </thead>
          <tbody>
            {weeks.map((w) => (
              <tr key={w.weekStart} className="border-t border-border">
                <th scope="row" className="p-2 font-normal">
                  {weekLabel(w.weekStart)}
                </th>
                <td className="p-2 text-right">{w.acceptedTaskCount}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </section>
  );
}
