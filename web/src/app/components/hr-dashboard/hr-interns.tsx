"use client";

import Link from "next/link";
import { useState } from "react";
import { ListLoading } from "@/app/components/ui/list-feedback";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { Button, buttonVariants } from "@/app/components/ui/button";
import { useAuthStore } from "@/hooks/use-auth-store";
import type { CompanyIntern } from "@/interface/internship-placement";
import { internshipPlacementService } from "@/services/internship-placement.service";
import { getErrorMessage } from "@/services/api";

const score = new Intl.NumberFormat("vi-VN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const cell = "px-4 py-4 align-top";

function InternProgress({ intern }: { intern: CompanyIntern }) {
  if (intern.progressStatus !== "AVAILABLE") {
    return (
      <span className="inline-flex rounded-lg bg-amber-50 px-2 py-1 text-xs font-medium text-amber-800">
        {intern.progressStatus === "UNAVAILABLE" ? "Tiến độ tạm thời không khả dụng" : "Chưa đồng bộ tiến độ"}
      </span>
    );
  }
  return (
    <dl className="space-y-1 text-sm tabular-nums">
      <div>
        <dt className="sr-only">Task nghiệm thu</dt>
        <dd className="font-medium">{intern.acceptedTaskCount == null ? "Chưa có số liệu nghiệm thu" : `${intern.acceptedTaskCount} task đã nghiệm thu`}</dd>
      </div>
      <div>
        <dt className="sr-only">Điểm tạm</dt>
        <dd className="text-muted-foreground">{intern.provisionalScore == null ? "Chưa có điểm" : `Điểm tạm ${score.format(intern.provisionalScore)} / 10`}</dd>
      </div>
    </dl>
  );
}

function InternDetailLink({ intern }: { intern: CompanyIntern }) {
  return (
    <Link
      href={`/hr/interns/${intern.userId}`}
      aria-label={`Xem chi tiết ${intern.fullName}`}
      className={buttonVariants({ variant: "outline", size: "sm", className: "min-h-11" })}
    >
      Xem chi tiết
    </Link>
  );
}

function InternList({ userId }: { userId: string | undefined }) {
  const [page, setPage] = useState(1);
  const query = useQuery({
    queryKey: ["hr-interns", userId, page],
    queryFn: ({ signal }) => internshipPlacementService.myInterns({ page }, signal),
    placeholderData: keepPreviousData,
  });
  const result = query.data;
  const pageCount = result ? Math.ceil(result.total / result.size) : 0;

  return (
    <section aria-labelledby="hr-intern-list" className="min-w-0 rounded-xl border border-border bg-card">
      <header className="flex flex-wrap items-center justify-between gap-2 border-b border-border px-4 py-4 md:px-6">
        <div>
          <h2 id="hr-intern-list" className="text-lg font-semibold text-heading">Đang phân công</h2>
          {result && <p className="mt-1 text-sm text-muted-foreground">{result.total} thực tập sinh</p>}
        </div>
        {result && (
          <Button variant="outline" className="min-h-11" disabled={query.isFetching} onClick={() => query.refetch()}>
            Tải lại
          </Button>
        )}
      </header>
      <div className="p-4 md:p-6" aria-busy={query.isFetching}>
        {query.isPending ? (
          <ListLoading />
        ) : query.error ? (
          <div role="alert" className="space-y-3">
            <p>{getErrorMessage(query.error)}</p>
            <Button variant="outline" className="min-h-11" onClick={() => query.refetch()}>Thử lại</Button>
          </div>
        ) : !result?.items.length ? (
          <p className="text-sm text-muted-foreground">Chưa có thực tập sinh được phân công cho doanh nghiệp. Chọn Tải lại để kiểm tra phân công mới.</p>
        ) : (
          <>
            <div className="space-y-4 lg:hidden">
              {result.items.map((intern) => (
                <article key={intern.id} className="min-w-0 rounded-xl border border-border p-4">
                  <h3 className="font-semibold text-heading wrap-anywhere">{intern.fullName}</h3>
                  <p className="mt-1 text-sm text-muted-foreground wrap-anywhere">{intern.jobTitle}</p>
                  <dl className="mt-4 space-y-2 text-sm">
                    <div>
                      <dt className="text-muted-foreground">Đợt IOC</dt>
                      <dd className="wrap-anywhere">{intern.batchName || intern.batchId}</dd>
                    </div>
                    <div>
                      <dt className="text-muted-foreground">Mentor</dt>
                      <dd className="wrap-anywhere">{intern.mentorEmail || "Chưa có thông tin mentor"}</dd>
                    </div>
                  </dl>
                  <div className="mt-4 border-t border-border pt-3"><InternProgress intern={intern} /></div>
                  <div className="mt-4"><InternDetailLink intern={intern} /></div>
                </article>
              ))}
            </div>
            <div className="hidden lg:block">
              <table className="w-full table-fixed text-left text-sm">
                <caption className="sr-only">Tiến độ thực tập sinh của công ty</caption>
                <thead className="bg-muted/40 text-heading">
                  <tr>
                    <th scope="col" className="w-[26%] px-4 py-3">Thực tập sinh</th>
                    <th scope="col" className="w-[17%] px-4 py-3">Đợt IOC</th>
                    <th scope="col" className="w-[21%] px-4 py-3">Mentor</th>
                    <th scope="col" className="w-[22%] px-4 py-3">Tiến độ</th>
                    <th scope="col" className="px-4 py-3"><span className="sr-only">Thao tác</span></th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {result.items.map((intern) => (
                    <tr key={intern.id}>
                      <th scope="row" className={cell + " font-normal wrap-anywhere"}>
                        <span className="font-semibold text-heading">{intern.fullName}</span>
                        <p className="mt-1 text-xs text-muted-foreground">{intern.jobTitle}</p>
                      </th>
                      <td className={cell + " wrap-anywhere"}>{intern.batchName || intern.batchId}</td>
                      <td className={cell + " wrap-anywhere"}>{intern.mentorEmail || "Chưa có thông tin mentor"}</td>
                      <td className={cell}><InternProgress intern={intern} /></td>
                      <td className={cell + " text-right"}><InternDetailLink intern={intern} /></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <p className="mt-4 text-xs text-muted-foreground">Điểm tạm là trung bình các task đã nghiệm thu có điểm, theo thang 10.</p>
          </>
        )}
        {(pageCount > 0 || page > 1) && (
          <nav aria-label="Phân trang thực tập sinh" className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-border pt-4">
            <span className="text-sm text-muted-foreground">
              {result ? `Trang ${result.page} / ${Math.max(1, pageCount)}` : `Trang ${page}`}
            </span>
            <div className="flex flex-wrap gap-2">
              <Button variant="outline" className="min-h-11" disabled={page === 1 || query.isFetching} onClick={() => setPage((current) => current - 1)}>Trang trước</Button>
              <Button variant="outline" className="min-h-11" disabled={page >= pageCount || query.isFetching} onClick={() => setPage((current) => current + 1)}>Trang sau</Button>
            </div>
          </nav>
        )}
      </div>
    </section>
  );
}

export function HrInterns() {
  const userId = useAuthStore((state) => state.user?.id);
  return (
    <div className="hr-page min-w-0 space-y-6">
      <TaskBanner
        eyebrow="Theo dõi IOC"
        title="Thực tập sinh của tôi"
        illustration="interns"
        description="Theo dõi tiến độ thực tập của ứng viên được phân công cho doanh nghiệp."
        compact
      />
      <InternList key={userId} userId={userId} />
    </div>
  );
}
