"use client";

import {
  PolarAngleAxis,
  PolarGrid,
  PolarRadiusAxis,
  Radar,
  RadarChart,
  ResponsiveContainer,
} from "recharts";

import type { RadarSkill } from "@/interface/learning-path";

interface SkillRadarProps {
  data: RadarSkill[] | null;
}

const MIN_AXES = 3;
const MAX_LABEL_LENGTH = 14;

function formatScore(value: number) {
  return value.toLocaleString("vi-VN", { maximumFractionDigits: 2 });
}

/** Cắt nhãn trục dài để không tràn ở màn hình hẹp. */
function shortenLabel(name: string) {
  return name.length > MAX_LABEL_LENGTH
    ? `${name.slice(0, MAX_LABEL_LENGTH - 1)}…`
    : name;
}

/** Radar hai lớp: điểm hiện tại (nét liền, tô nhạt) và mức yêu cầu (nét đứt), kèm bảng số. */
export function SkillRadar({ data }: SkillRadarProps) {
  if (data === null) {
    return (
      <p role="status" className="text-sm text-muted-foreground">
        Chưa tải được dữ liệu radar, vui lòng thử lại sau
      </p>
    );
  }

  const chartData = data.map((item) => ({
    name: shortenLabel(item.skill.name),
    current: item.current,
    required: item.required,
  }));

  return (
    <div className="space-y-4">
      {data.length >= MIN_AXES && (
        <div className="flex flex-col items-center gap-3">
          <div
            role="img"
            aria-label="Radar kỹ năng: hiện tại so với yêu cầu"
            className="h-[320px] w-full max-w-md"
          >
            <ResponsiveContainer width="100%" height="100%">
              <RadarChart
                data={chartData}
                outerRadius="65%"
                margin={{ top: 16, right: 32, bottom: 16, left: 32 }}
              >
                <PolarGrid stroke="var(--color-border)" />
                <PolarAngleAxis
                  dataKey="name"
                  tick={{ fontSize: 11, fill: "var(--color-muted-foreground)" }}
                />
                <PolarRadiusAxis
                  angle={90}
                  domain={[0, 100]}
                  tickCount={5}
                  tick={{ fontSize: 10, fill: "var(--color-muted-foreground)" }}
                  axisLine={false}
                />
                <Radar
                  name="Hiện tại"
                  dataKey="current"
                  stroke="var(--color-primary)"
                  strokeWidth={2}
                  fill="var(--color-primary)"
                  fillOpacity={0.2}
                  isAnimationActive={false}
                />
                <Radar
                  name="Yêu cầu"
                  dataKey="required"
                  stroke="var(--color-foreground)"
                  strokeWidth={2}
                  strokeDasharray="6 4"
                  fill="none"
                  isAnimationActive={false}
                />
              </RadarChart>
            </ResponsiveContainer>
          </div>
          <ul className="flex flex-wrap justify-center gap-4 text-xs text-foreground">
            <li className="flex items-center gap-2">
              <svg width="28" height="8" aria-hidden="true">
                <line
                  x1="0"
                  y1="4"
                  x2="28"
                  y2="4"
                  stroke="var(--color-primary)"
                  strokeWidth="2"
                />
              </svg>
              Hiện tại
            </li>
            <li className="flex items-center gap-2">
              <svg width="28" height="8" aria-hidden="true">
                <line
                  x1="0"
                  y1="4"
                  x2="28"
                  y2="4"
                  stroke="var(--color-foreground)"
                  strokeWidth="2"
                  strokeDasharray="6 4"
                />
              </svg>
              Yêu cầu
            </li>
          </ul>
        </div>
      )}

      <div className="overflow-x-auto rounded-xl border bg-card">
        <table className="w-full text-sm">
          <caption className="sr-only">
            Điểm hiện tại và mức yêu cầu của từng kỹ năng
          </caption>
          <thead>
            <tr className="border-b bg-muted/50 text-xs font-semibold text-muted-foreground">
              <th scope="col" className="px-4 py-3 text-left font-semibold">
                Kỹ năng
              </th>
              <th scope="col" className="px-4 py-3 text-right font-semibold">
                Hiện tại
              </th>
              <th scope="col" className="px-4 py-3 text-right font-semibold">
                Yêu cầu
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border">
            {data.map((item) => (
              <tr key={item.skill.id}>
                <td className="break-words px-4 py-3 text-left font-semibold text-foreground">
                  {item.skill.name}
                </td>
                <td className="px-4 py-3 text-right tabular-nums">
                  {formatScore(item.current)}
                </td>
                <td className="px-4 py-3 text-right tabular-nums">
                  {formatScore(item.required)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}
