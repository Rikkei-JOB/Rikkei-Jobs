"use client";

import { ListEmpty, ListError, ListLoading } from "@/app/components/ui/list-feedback";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { ChevronRight } from "lucide-react";
import { PracticeJobForm } from "@/app/components/interview-practice/practice-job-form";
import { BADGE, ITEM_CARD, META, SECTION_TITLE, TONE } from "@/app/components/profile/display";
import { usePracticeHistory, useStartPractice } from "@/hooks/use-interview-practice";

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

  const begin = (jobId: string) => start.mutate(jobId, { onSuccess: practice => router.push(`/candidate/interview-practice/${practice.id}`) });

  return <div className="mx-auto w-full max-w-4xl space-y-6 px-4 py-6">
    <div>
      <h1 className="text-2xl font-semibold text-[#051A53]">Luyện phỏng vấn với AI</h1>
      <p className={META}>Chọn một tin tuyển dụng, AI hỏi 5 câu (3 kỹ thuật theo kỹ năng của tin, 2 hành vi) và chấm từng câu trả lời.</p>
    </div>

    <section aria-labelledby="practice-start" className={`${ITEM_CARD} space-y-3 p-5`}>
      <h2 id="practice-start" className={SECTION_TITLE}>Bắt đầu buổi luyện mới</h2>
      <PracticeJobForm pending={start.isPending} error={start.error} onStart={begin} />
    </section>

    <section aria-labelledby="practice-history" className="space-y-3">
      <h2 id="practice-history" className={SECTION_TITLE}>Lịch sử luyện</h2>
      {history.isPending ? <ListLoading /> : history.isError ? (
        <ListError error={history.error} pending={history.isFetching} retry={() => void history.refetch()} />
      ) : history.data.length === 0 ? (
        <ListEmpty action={<a href="#practice-start" className="font-semibold text-primary underline">Chọn tin để bắt đầu luyện</a>}>Bạn chưa luyện buổi nào.</ListEmpty>
      ) : null}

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
