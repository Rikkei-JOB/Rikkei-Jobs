"use client";

import { Button } from "@/app/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/app/components/ui/card";
import { useUpskillingSummary } from "@/hooks/use-upskilling";
import { getErrorMessage } from "@/services/api";

/** Hai thẻ số tổng của màn đào tạo bổ sung: đang học và đã hoàn thành. */
export function UpskillingSummaryCards() {
  const { data, isPending, isError, error, refetch, isFetching } = useUpskillingSummary();

  if (isPending) {
    return (
      <div role="status" aria-live="polite" className="grid gap-4 sm:grid-cols-2">
        <span className="sr-only">Đang tải số liệu tổng…</span>
        {[0, 1].map((i) => (
          <div key={i} aria-hidden="true" className="h-28 animate-pulse rounded-xl border border-border bg-muted" />
        ))}
      </div>
    );
  }

  if (isError) {
    return (
      <div
        role="alert"
        className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-destructive/30 bg-destructive/5 p-4 text-sm"
      >
        <span>{getErrorMessage(error, "Không tải được số liệu tổng.")}</span>
        <Button type="button" variant="outline" size="sm" onClick={() => void refetch()} disabled={isFetching}>
          Thử lại
        </Button>
      </div>
    );
  }

  const cards = [
    { label: "Đang học", value: data.learningCount },
    { label: "Đã hoàn thành", value: data.completedCount },
  ];

  return (
    <div className="grid gap-4 sm:grid-cols-2">
      {cards.map((card) => (
        <Card key={card.label} role="group" aria-label={`${card.label}: ${card.value.toLocaleString("vi-VN")} ứng viên`}>
          <CardHeader>
            <CardTitle className="text-sm font-medium text-muted-foreground">{card.label}</CardTitle>
          </CardHeader>
          <CardContent>
            <p className="text-4xl font-semibold tabular-nums">{card.value.toLocaleString("vi-VN")}</p>
            <p className="mt-1 text-xs text-muted-foreground">ứng viên</p>
          </CardContent>
        </Card>
      ))}
    </div>
  );
}
