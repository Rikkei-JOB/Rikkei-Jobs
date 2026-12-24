"use client";

import { useSyncExternalStore } from "react";
import { Bar, BarChart, LabelList, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";

import { Button } from "@/app/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/app/components/ui/card";
import { useUpskillingSummary } from "@/hooks/use-upskilling";
import { getErrorMessage } from "@/services/api";

const MAX_LABEL_LENGTH = 18;
const ROW_HEIGHT = 44;
const MIN_HEIGHT = 160;

const subscribeNoop = () => () => {};

/** Chỉ true sau khi mount ở client; tránh vẽ recharts khi SSR (kích thước 0). */
function useMounted() {
  return useSyncExternalStore(
    subscribeNoop,
    () => true,
    () => false,
  );
}

/** Cắt tên kỹ năng dài trên trục; tên đầy đủ nằm trong tooltip. */
function shortenLabel(name: string) {
  return name.length > MAX_LABEL_LENGTH ? `${name.slice(0, MAX_LABEL_LENGTH - 1)}…` : name;
}

/** Biểu đồ cột ngang: tối đa 5 kỹ năng đang thiếu nhiều ứng viên nhất. */
export function UpskillingTopSkillsChart() {
  const mounted = useMounted();
  const { data, isPending, isError, error, refetch, isFetching } = useUpskillingSummary();

  let body;
  if (isPending) {
    body = (
      <p role="status" aria-live="polite" className="text-sm text-muted-foreground">
        Đang tải biểu đồ…
      </p>
    );
  } else if (isError) {
    body = (
      <div role="alert" className="flex flex-wrap items-center justify-between gap-3 text-sm">
        <span>{getErrorMessage(error, "Không tải được biểu đồ.")}</span>
        <Button type="button" variant="outline" size="sm" onClick={() => void refetch()} disabled={isFetching}>
          Thử lại
        </Button>
      </div>
    );
  } else if (data.topMissingSkills.length === 0) {
    body = <p className="text-sm text-muted-foreground">Chưa có dữ liệu kỹ năng thiếu</p>;
  } else {
    const skills = data.topMissingSkills.slice(0, 5);
    const chartData = skills.map((s) => ({
      fullName: s.name,
      name: shortenLabel(s.name),
      candidateCount: s.candidateCount,
    }));
    const height = Math.max(MIN_HEIGHT, skills.length * ROW_HEIGHT);
    const summary = skills.map((s) => `${s.name} ${s.candidateCount} ứng viên`).join(", ");

    body = (
      <>
        <div role="img" aria-label={`Biểu đồ cột: ${summary}`} style={{ height }} className="w-full">
          {mounted && (
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={chartData}
                layout="vertical"
                margin={{ top: 4, right: 32, bottom: 4, left: 4 }}
                barCategoryGap={12}
              >
                <XAxis
                  type="number"
                  domain={[0, "dataMax"]}
                  allowDecimals={false}
                  tick={{ fontSize: 11, fill: "var(--color-muted-foreground)" }}
                  axisLine={{ stroke: "var(--color-border)" }}
                  tickLine={false}
                />
                <YAxis
                  type="category"
                  dataKey="name"
                  width={130}
                  tick={{ fontSize: 12, fill: "var(--color-foreground)" }}
                  axisLine={false}
                  tickLine={false}
                />
                <Tooltip
                  cursor={{ fill: "var(--color-muted)", opacity: 0.5 }}
                  formatter={(value) => [`${value} ứng viên`, "Còn thiếu"]}
                  labelFormatter={(_, payload) => payload?.[0]?.payload?.fullName ?? ""}
                />
                <Bar
                  dataKey="candidateCount"
                  fill="var(--color-primary)"
                  radius={[0, 4, 4, 0]}
                  barSize={20}
                  isAnimationActive={false}
                >
                  <LabelList
                    dataKey="candidateCount"
                    position="right"
                    style={{ fontSize: 12, fill: "var(--color-foreground)" }}
                  />
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          )}
        </div>
        <table className="sr-only">
          <caption>Số ứng viên còn thiếu từng kỹ năng</caption>
          <thead>
            <tr>
              <th scope="col">Kỹ năng</th>
              <th scope="col">Số ứng viên</th>
            </tr>
          </thead>
          <tbody>
            {skills.map((s) => (
              <tr key={s.skillId}>
                <td>{s.name}</td>
                <td>{s.candidateCount}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </>
    );
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Kỹ năng đang thiếu nhiều nhất</CardTitle>
        <CardDescription>Số ứng viên còn thiếu từng kỹ năng, theo mục tiêu hiện tại</CardDescription>
      </CardHeader>
      <CardContent>{body}</CardContent>
    </Card>
  );
}
