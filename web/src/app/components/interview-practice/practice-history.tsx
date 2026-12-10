"use client";

import * as React from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { ChevronRight, Mic } from "lucide-react";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { Label } from "@/app/components/ui/label";
import { SelectMenu, type SelectOption } from "@/app/components/ui/select-menu";
import { BADGE, ITEM_CARD, META, PRIMARY_CTA, SECTION_TITLE, TONE } from "@/app/components/profile/display";
import { usePracticeHistory, useStartPractice } from "@/hooks/use-interview-practice";
import { getErrorMessage } from "@/services/api";
import { EMPTY_FILTERS, jobBoardService } from "@/services/job-board.service";

export const PRACTICE_STATUS = {
  IN_PROGRESS: { label: "Đang luyện", tone: TONE.warning },
  DONE: { label: "Đã xong", tone: TONE.success },
} as const;

const dateTime = (iso: string) => new Date(iso).toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });

/** AI-03: chọn JD để bắt đầu và danh sách các phiên đã luyện. */
export function PracticeHistory() {
  const router = useRouter();
  const history = usePracticeHistory();
  const start = useStartPractice();
  const [jobs, setJobs] = React.useState<SelectOption[]>([]);
  const [jobsError, setJobsError] = React.useState(false);
  const [jobId, setJobId] = React.useState("");

  React.useEffect(() => {
    let ignore = false;
    jobBoardService.search({ ...EMPTY_FILTERS, sort: "match" }, 1, 50, []).then(page => {
      if (!ignore) setJobs(page.items.map(j => ({ value: j.id, label: `${j.title} · ${j.company.name}` })));
    }).catch(() => { if (!ignore) setJobsError(true); });
    return () => { ignore = true; };
  }, []);

  const begin = () => start.mutate(jobId, { onSuccess: practice => router.push(`/candidate/interview-practice/${practice.id}`) });

  return <div className="mx-auto w-full max-w-4xl space-y-6 px-4 py-6">
    <div>
      <h1 className="text-2xl font-semibold text-[#051A53]">Luyện phỏng vấn với AI</h1>
      <p className={META}>Chọn một tin tuyển dụng, AI hỏi 5 câu (3 kỹ thuật theo kỹ năng của tin, 2 hành vi) và chấm từng câu trả lời.</p>
    </div>

    <section aria-labelledby="practice-start" className={`${ITEM_CARD} space-y-3 p-5`}>
      <h2 id="practice-start" className={SECTION_TITLE}>Bắt đầu buổi luyện mới</h2>
      <div className="space-y-1.5">
        <Label htmlFor="practice-job">Tin tuyển dụng</Label>
        <SelectMenu id="practice-job" value={jobId} onValueChange={setJobId} disabled={start.isPending}
          options={[{ value: "", label: jobs.length ? "Chọn tin tuyển dụng" : "Đang tải tin tuyển dụng…" }, ...jobs]} />
        {jobsError && <p className="text-sm text-[#B91C1C]">Không tải được danh sách tin tuyển dụng, vui lòng tải lại trang.</p>}
      </div>
      {start.isError && <Alert variant="destructive">{getErrorMessage(start.error, "Không tạo được câu hỏi. Vui lòng thử lại.")}</Alert>}
      <Button className={PRIMARY_CTA} disabled={!jobId || start.isPending} onClick={begin}>
        <Mic aria-hidden="true" />{start.isPending ? "AI đang soạn câu hỏi…" : "Bắt đầu luyện"}
      </Button>
    </section>

    <section aria-labelledby="practice-history" className="space-y-3">
      <h2 id="practice-history" className={SECTION_TITLE}>Lịch sử luyện</h2>
      {history.isPending && <p role="status" className={META}>Đang tải…</p>}
      {history.isError && <Alert variant="destructive">{getErrorMessage(history.error, "Không tải được lịch sử.")}</Alert>}
      {history.data?.length === 0 && <p className={META}>Bạn chưa luyện buổi nào.</p>}
      <ul className="space-y-2">
        {history.data?.map(p => <li key={p.id}>
          <Link href={`/candidate/interview-practice/${p.id}`} className={`${ITEM_CARD} flex items-center justify-between gap-3 p-4`}>
            <div className="min-w-0 space-y-1">
              <p className="truncate font-semibold text-[#051A53]">{p.jobTitle}</p>
              <p className={META}>{dateTime(p.createdAt)}</p>
            </div>
            <div className="flex shrink-0 items-center gap-3">
              {p.overallScore !== null && <span className="text-lg font-bold text-[#051A53]">{p.overallScore}/10</span>}
              <span className={`${BADGE} ${PRACTICE_STATUS[p.status].tone}`}>{PRACTICE_STATUS[p.status].label}</span>
              <ChevronRight aria-hidden="true" className="size-5 text-[#64748B]" />
            </div>
          </Link>
        </li>)}
      </ul>
    </section>
  </div>;
}
