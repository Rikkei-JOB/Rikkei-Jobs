"use client";
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { cn } from "cn";
import { useAuthStore } from "@/hooks/use-auth-store";
import { api, getErrorMessage } from "@/services/api";
import { Button } from "@/app/components/ui/button";
import { WeeklyAcceptedChart } from "./weekly-accepted-chart";
import type {
  InternshipSource,
  InternshipDetail as Detail,
  CompanyInternDetail,
} from "@/interface/internship-detail";
const number = new Intl.NumberFormat("vi-VN", {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});
export const score = (value: number | null) =>
  value == null ? "Chưa có điểm" : `${number.format(value)} / 10`;
function date(value: string) {
  return new Date(value).toLocaleDateString("vi-VN", {
    timeZone: "Asia/Ho_Chi_Minh",
  });
}
export function InternshipDetail({ source }: { source: InternshipSource }) {
  const [page, setPage] = useState(1);
  const company = source.kind === "company";
  const viewer = useAuthStore((s) => s.user?.id);
  const path =
    source.kind === "company"
      ? `/companies/me/interns/${source.userId}`
      : source.kind === "public"
        ? `/profile/public/${encodeURIComponent(source.token)}/internships/${source.id}`
        : `/profiles/${source.userId}/internships/${source.id}`;
  const query = useQuery({
    queryKey: ["internship-detail", viewer, path, page],
    staleTime: 0,
    gcTime: 0,
    retry: false,
    queryFn: async ({ signal }) => {
      if (source.kind === "company") {
        const result = (
          await api.get<CompanyInternDetail>(path, {
            params: { page, size: 20 },
            signal,
          })
        ).data;
        return {
          detail: result.progress,
          status: result.progressStatus,
          name: result.fullName,
          jobTitle: result.jobTitle,
          batchId: result.batchId,
        };
      }
      return {
        detail: (
          await api.get<Detail>(path, { params: { page, size: 20 }, signal })
        ).data,
        status: "AVAILABLE",
        name: null,
        jobTitle: null,
        batchId: null,
      };
    },
  });
  const heading = company && (
    <h1 className="text-2xl font-bold text-heading wrap-anywhere md:text-3xl">
      {query.data?.name || "Chi tiết thực tập sinh"}
    </h1>
  );
  if (query.isPending)
    return (
      <>
        {heading}
        <p role="status" className="py-6 text-sm text-muted-foreground">Đang tải chi tiết thực tập…</p>
      </>
    );
  if (query.error)
    return (
      <>
        {heading}
        <div role="alert" className="space-y-3 rounded-xl border border-destructive/30 p-4">
          <p>{getErrorMessage(query.error)}</p>
          <Button variant="outline" onClick={() => query.refetch()}>Thử lại</Button>
        </div>
      </>
    );
  if (!query.data?.detail)
    return (
      <>
        {company && (
          <header className="space-y-2">
            {heading}
            <p className="text-sm text-muted-foreground wrap-anywhere">{query.data?.jobTitle} · Đợt IOC {query.data?.batchId}</p>
          </header>
        )}
        <div className="space-y-3 rounded-xl border border-border bg-card p-6">
          <p>
            {query.data?.status === "NOT_SYNCED" ? "Chưa đồng bộ tiến độ" : "Tiến độ tạm thời không khả dụng"}
          </p>
          <Button variant="outline" onClick={() => query.refetch()}>Thử lại</Button>
        </div>
      </>
    );
  const d = query.data.detail;
  const mentor = d.mentorName || d.mentorEmail || "Chưa có thông tin mentor";
  const completed = d.status === "COMPLETED";
  return (
    <div className="min-w-0 space-y-6 text-sm leading-[22px]">
      <div className="rounded-xl border border-border bg-card p-4 md:p-6">
        {company ? (
          <header className="space-y-2 border-b border-border pb-4">
            <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-2">
              <div className="min-w-0">{heading}</div>
              <span className={cn("rounded-lg px-2 py-1 text-xs font-medium", completed ? "bg-green-50 text-green-800" : "bg-blue-50 text-blue-800")}>
                {completed ? "Đã hoàn thành" : "Đang thực tập"}
              </span>
            </div>
            <p className="font-medium text-heading wrap-anywhere">{query.data.jobTitle}</p>
            <p className="text-muted-foreground wrap-anywhere">Đợt IOC · {d.batchName || d.batchId}</p>
            <p className="text-muted-foreground wrap-anywhere">Mentor · {mentor}</p>
          </header>
        ) : <h3 className="text-lg font-semibold text-heading">{d.batchName || d.batchId}</h3>}
        <p className="mt-2 break-words">{d.topicName || "Chưa có đề tài"}</p>
        {!company && <p className="mt-1 break-all text-muted-foreground">Mentor: {mentor}</p>}
        <dl className={cn("mt-4 grid gap-4 sm:grid-cols-3", company && "[&>div]:rounded-lg [&>div]:bg-muted/40 [&>div]:p-3 [&_dd]:tabular-nums")}>
          <div>
            <dt className="text-muted-foreground">Task nghiệm thu</dt>
            <dd className="mt-1 font-semibold">
              {d.summary.acceptedTaskCount}
            </dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Điểm trung bình task</dt>
            <dd className="mt-1 font-semibold">
              {score(d.summary.provisionalScore)}
            </dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Điểm cuối kỳ</dt>
            <dd className="mt-1 font-semibold">
              {!company && d.finalScore == null ? "Đang thực tập" : score(d.finalScore)}
            </dd>
          </div>
        </dl>
      </div>
      {company && (
        <WeeklyAcceptedChart weeks={d.weeklyAcceptedTasks} />
      )}
      <section aria-label="Task đã nghiệm thu" className="space-y-3">
        <h3 className="text-lg font-semibold text-heading">
          Task đã nghiệm thu
        </h3>
        {!d.tasks.total ? (
          <p className="text-muted-foreground">Chưa có task được nghiệm thu.</p>
        ) : (
          <>
            <div
              className="overflow-x-auto rounded-xl border border-border"
              tabIndex={0}
              aria-label="Bảng task nghiệm thu có thể cuộn ngang"
            >
              <table className="w-full min-w-96 text-left">
                <caption className="sr-only">Task đã nghiệm thu</caption>
                <thead className="bg-muted/40">
                  <tr>
                    <th scope="col" className="p-3">
                      Tên task
                    </th>
                    <th scope="col" className="p-3 text-right">
                      Điểm
                    </th>
                    <th scope="col" className="p-3">
                      Ngày nghiệm thu
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {d.tasks.items.map((t) => (
                    <tr key={t.id} className="border-t border-border">
                      <td className="p-3 [overflow-wrap:anywhere]">
                        {t.title}
                      </td>
                      <td className="whitespace-nowrap p-3 text-right">
                        {score(t.acceptedScore)}
                      </td>
                      <td className="whitespace-nowrap p-3">
                        {date(t.acceptedAt)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <nav
              aria-label="Phân trang task"
              className="flex flex-wrap items-center justify-between gap-3"
            >
              <span className="text-muted-foreground">
                Trang {page} /{" "}
                {Math.max(1, Math.ceil(d.tasks.total / d.tasks.size))}
              </span>
              <div className="flex gap-2">
                <Button
                  variant="outline"
                  disabled={page === 1}
                  onClick={() => setPage((p) => p - 1)}
                >
                  Trang trước
                </Button>
                <Button
                  variant="outline"
                  disabled={page * d.tasks.size >= d.tasks.total}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Trang sau
                </Button>
              </div>
            </nav>
          </>
        )}
      </section>
      <section aria-label="Nhận xét mentor" className="space-y-3">
        <h3 className="text-lg font-semibold text-heading">Nhận xét mentor</h3>
        {d.mentorFeedback.status === "UNAVAILABLE" ? (
          <p className="text-muted-foreground">
            Nhận xét mentor tạm thời không khả dụng
          </p>
        ) : d.mentorFeedback.status === "UNLINKED" ? (
          <p className="text-muted-foreground">
            Chưa liên kết nhận xét cho đợt này
          </p>
        ) : !d.mentorFeedback.items.length ? (
          <p className="text-muted-foreground">
            Chưa có nhận xét mentor đã gửi.
          </p>
        ) : (
          d.mentorFeedback.items.map((c, i) => (
            <article
              key={`${c.submittedAt}-${i}`}
              className="rounded-xl border border-border p-4"
            >
              <p className="font-medium">{c.mentorName}</p>
              <p className="mt-2 whitespace-pre-line break-words">
                {c.overallComment}
              </p>
              <p className="mt-2 text-xs text-muted-foreground">
                {date(c.submittedAt)}
              </p>
            </article>
          ))
        )}
      </section>
      <p className="text-xs text-muted-foreground">
        Đồng bộ gần nhất:{" "}
        {new Date(d.syncedAt).toLocaleString("vi-VN", {
          timeZone: "Asia/Ho_Chi_Minh",
        })}
      </p>
    </div>
  );
}
