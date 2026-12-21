"use client";

import { useEffect } from "react";
import { Button } from "@/app/components/ui/button";
import {
  missingSkillsSummary,
  readinessLabel,
  statusLabel,
  targetLabel,
} from "@/app/components/upskilling/upskilling-format";
import { useUpskillingFilters } from "@/app/components/upskilling/use-upskilling-filters";
import { useUpskillingList } from "@/hooks/use-upskilling";
import type { UpskillingEnrollment } from "@/interface/upskilling";
import { getErrorMessage } from "@/services/api";

const DEFAULT_SIZE = 20;

/** Cột "Khoá học": số khoá và tiến độ trung bình; chi tiết từng khoá nằm trong title. */
function enrollmentSummary(enrollments: UpskillingEnrollment[] | null | undefined) {
  const list = Array.isArray(enrollments) ? enrollments : [];
  if (list.length === 0) return { text: "Chưa có khoá", title: "Chưa ghi danh khoá nào" };
  const progresses = list.map((e) => e.progress).filter((p) => typeof p === "number" && Number.isFinite(p));
  const avg = progresses.length ? Math.round(progresses.reduce((a, b) => a + b, 0) / progresses.length) : null;
  return {
    text: avg === null ? `${list.length} khoá` : `${list.length} khoá · TB ${avg}%`,
    title: list
      .map((e) => {
        const p = typeof e.progress === "number" && Number.isFinite(e.progress) ? `${Math.round(e.progress)}%` : "chưa rõ tiến độ";
        return `${e.course?.name ?? "Khoá học"}: ${statusLabel(e.status)}, ${p}`;
      })
      .join("\n"),
  };
}

/** Bảng ứng viên đào tạo bổ sung có phân trang; bấm một dòng để chọn ứng viên. */
export function UpskillingTable() {
  const { filters, page, candidateId, setPage, selectCandidate } = useUpskillingFilters();
  const { data, isPending, isError, error, refetch, isFetching, isPlaceholderData } = useUpskillingList(filters, page);
  const hasFilter = Boolean(filters.classCode || filters.courseName || filters.status || filters.skillId);

  const size = data && data.size > 0 ? data.size : DEFAULT_SIZE;
  const lastPage = data ? Math.max(1, Math.ceil(data.total / size)) : 1;

  // Trang vượt cuối (xoá dữ liệu, sửa URL tay) mà không có dòng nào: về trang cuối hợp lệ.
  useEffect(() => {
    if (data && !isPlaceholderData && data.items.length === 0 && data.total > 0 && page > lastPage) {
      setPage(lastPage);
    }
  }, [data, isPlaceholderData, page, lastPage, setPage]);

  if (isPending) {
    return (
      <div role="status" aria-live="polite" className="space-y-2">
        <span className="sr-only">Đang tải danh sách ứng viên…</span>
        {[0, 1, 2, 3].map((i) => (
          <div key={i} aria-hidden="true" className="h-12 animate-pulse rounded-lg border border-border bg-muted" />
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
        <span>{getErrorMessage(error, "Không tải được danh sách ứng viên.")}</span>
        <Button type="button" variant="outline" size="sm" onClick={() => void refetch()} disabled={isFetching}>
          Thử lại
        </Button>
      </div>
    );
  }

  const total = Number.isFinite(data.total) ? data.total : 0;

  if (data.items.length === 0 && total === 0) {
    return (
      <p className="rounded-xl border border-dashed border-border p-6 text-center text-sm text-muted-foreground">
        {hasFilter
          ? "Không có ứng viên nào khớp bộ lọc"
          : "Chưa có ứng viên nào ghi danh khoá đào tạo bổ sung"}
      </p>
    );
  }

  return (
    <section aria-label="Danh sách ứng viên đào tạo bổ sung" className="space-y-3">
      <div className="overflow-x-auto rounded-xl border border-border bg-card">
        <table className="w-full min-w-[56rem] table-fixed border-collapse text-left text-sm">
          <thead className="bg-muted/50 text-xs text-muted-foreground">
            <tr>
              <th scope="col" className="w-[16%] px-3 py-2 font-semibold">Họ tên</th>
              <th scope="col" className="w-[9%] px-3 py-2 font-semibold">Lớp</th>
              <th scope="col" className="w-[14%] px-3 py-2 font-semibold">Khoá</th>
              <th scope="col" className="w-[14%] px-3 py-2 font-semibold">Mục tiêu</th>
              <th scope="col" className="w-[11%] px-3 py-2 font-semibold">Readiness</th>
              <th scope="col" className="w-[20%] px-3 py-2 font-semibold">Kỹ năng thiếu</th>
              <th scope="col" className="w-[16%] px-3 py-2 font-semibold">Khoá học</th>
            </tr>
          </thead>
          <tbody>
            {data.items.map((row) => {
              const selected = row.candidate.userId === candidateId;
              const { shown, extra } = missingSkillsSummary(row.missingSkills);
              const courses = enrollmentSummary(row.enrollments);
              const name = row.candidate.fullName?.trim() || "Chưa có tên";
              return (
                <tr
                  key={row.candidate.userId}
                  aria-current={selected ? "true" : undefined}
                  onClick={() => selectCandidate(row.candidate.userId)}
                  className={`cursor-pointer border-t border-border align-top hover:bg-muted/40 ${selected ? "bg-primary/5 ring-1 ring-inset ring-primary/30" : ""}`}
                >
                  <td className="px-3 py-2">
                    <button
                      type="button"
                      title={name}
                      onClick={(e) => {
                        e.stopPropagation();
                        selectCandidate(row.candidate.userId);
                      }}
                      className="block max-w-full break-words text-left font-semibold text-primary underline-offset-2 hover:underline focus-visible:ring-2 focus-visible:ring-ring/40 focus-visible:outline-none"
                    >
                      {name}
                    </button>
                  </td>
                  <td className="break-words px-3 py-2" title={row.classCode || undefined}>{row.classCode || "—"}</td>
                  <td className="break-words px-3 py-2" title={row.courseName || undefined}>{row.courseName || "—"}</td>
                  <td className="break-words px-3 py-2">{targetLabel(row.target)}</td>
                  <td className="px-3 py-2 tabular-nums">{readinessLabel(row.readiness)}</td>
                  <td className="px-3 py-2">
                    {shown.length === 0 ? (
                      <span className="text-muted-foreground">Không thiếu</span>
                    ) : (
                      <ul className="flex flex-wrap gap-1">
                        {shown.map((s) => (
                          <li
                            key={s.skillId}
                            title={s.name}
                            className="max-w-full truncate rounded-full bg-muted px-2 py-0.5 text-xs"
                          >
                            {s.name}
                          </li>
                        ))}
                        {extra > 0 && (
                          <li className="rounded-full bg-muted px-2 py-0.5 text-xs" aria-label={`và ${extra} kỹ năng khác`}>
                            +{extra}
                          </li>
                        )}
                      </ul>
                    )}
                  </td>
                  <td className="break-words px-3 py-2 whitespace-pre-line" title={courses.title}>{courses.text}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      <nav aria-label="Phân trang ứng viên" className="flex flex-wrap items-center justify-between gap-3 text-sm">
        <span>
          Trang {Math.min(page, lastPage)} / {lastPage} · {total.toLocaleString("vi-VN")} ứng viên
          {isFetching && <span className="ml-2 text-muted-foreground" role="status">Đang cập nhật…</span>}
        </span>
        <div className="flex gap-2">
          <Button type="button" variant="outline" size="sm" disabled={page <= 1} onClick={() => setPage(page - 1)}>
            Trước
          </Button>
          <Button type="button" variant="outline" size="sm" disabled={page >= lastPage} onClick={() => setPage(page + 1)}>
            Sau
          </Button>
        </div>
      </nav>
    </section>
  );
}
