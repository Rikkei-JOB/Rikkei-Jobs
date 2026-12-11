"use client";

import * as React from "react";
import Link from "next/link";
import { ArrowLeft, ArrowRight, Flag, Send } from "lucide-react";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { Label } from "@/app/components/ui/label";
import { BADGE, ITEM_CARD, META, PRIMARY_CTA, SECONDARY_CTA, SECTION_TITLE, TONE } from "@/app/components/profile/display";
import { PRACTICE_STATUS } from "@/app/components/interview-practice/practice-history";
import { useAnswerQuestion, useFinishPractice, usePractice } from "@/hooks/use-interview-practice";
import { getErrorMessage } from "@/services/api";
import type { Practice, PracticeQuestion } from "@/services/interview-practice.service";

const TYPE_LABEL = { TECH: "Kỹ thuật", BEHAVIOR: "Hành vi" } as const;
const MAX_ANSWER = 4000;

const scoreTone = (score: number) => (score >= 8 ? TONE.success : score >= 5 ? TONE.warning : TONE.danger);

/**
 * AI-03: một phiên luyện. Câu hiện tại là câu đầu tiên chưa có điểm, nên tải lại trang hay mở lại từ lịch sử
 * đều tiếp tục đúng chỗ. Phiên DONE thì hiện trang kết quả.
 */
export function PracticeSession({ id }: { id: string }) {
  const practice = usePractice(id);

  return <div className="mx-auto w-full max-w-3xl space-y-6 px-4 py-6">
    <Link href="/candidate/interview-practice" className={`${META} inline-flex items-center gap-1 hover:text-[#B4232D]`}>
      <ArrowLeft aria-hidden="true" className="size-4" />Lịch sử luyện phỏng vấn
    </Link>
    {practice.isPending && <p role="status" className={META}>Đang tải…</p>}
    {practice.isError && <Alert variant="destructive">{getErrorMessage(practice.error, "Không tải được buổi luyện.")}</Alert>}
    {practice.data && (practice.data.status === "DONE" ? <PracticeResult practice={practice.data} /> : <PracticeRun practice={practice.data} />)}
  </div>;
}

function PracticeRun({ practice }: { practice: Practice }) {
  const answer = useAnswerQuestion(practice.id);
  const finish = useFinishPractice(practice.id);
  // Câu vừa chấm: giữ lại trên màn để đọc nhận xét tới khi bấm "Câu tiếp".
  const [reviewing, setReviewing] = React.useState<string | null>(null);
  const [text, setText] = React.useState("");

  const current = practice.questions.find(q => q.id === reviewing) ?? practice.questions.find(q => q.score === null);
  const total = practice.questions.length;
  const done = practice.questions.filter(q => q.score !== null).length;

  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    if (!current || !text.trim()) return;
    answer.mutate({ questionId: current.id, answer: text.trim() }, { onSuccess: q => { setReviewing(q.id); setText(""); } });
  };
  const next = () => { setReviewing(null); answer.reset(); };

  return <>
    <header className="space-y-2">
      <h1 className="text-2xl font-semibold text-[#051A53]">{practice.jobTitle}</h1>
      <div className="flex items-center gap-3">
        <div className="h-2 flex-1 overflow-hidden rounded-full bg-slate-100" role="progressbar" aria-label="Tiến độ"
          aria-valuemin={0} aria-valuemax={total} aria-valuenow={done}>
          <div className="h-full bg-[#B4232D] transition-[width]" style={{ width: `${(done / total) * 100}%` }} />
        </div>
        <span className={META}>{done}/{total} câu</span>
      </div>
    </header>

    {current ? <section aria-labelledby="practice-question" className={`${ITEM_CARD} space-y-4 p-5`}>
      <div className="flex items-center gap-2">
        <span className={META}>Câu {current.order}/{total}</span>
        <span className={`${BADGE} ${TONE.info}`}>{TYPE_LABEL[current.type]}</span>
      </div>
      <h2 id="practice-question" className="text-lg font-semibold leading-relaxed [overflow-wrap:anywhere] text-[#051A53]">{current.question}</h2>

      {current.score === null ? <form onSubmit={submit} className="space-y-3">
        <Label htmlFor="practice-answer">Câu trả lời của bạn</Label>
        <textarea id="practice-answer" rows={7} maxLength={MAX_ANSWER} value={text} disabled={answer.isPending}
          onChange={event => setText(event.target.value)} placeholder="Trả lời như đang phỏng vấn thật: bối cảnh, bạn đã làm gì, kết quả ra sao…"
          className="w-full rounded-xl border border-[#CBD5E1] bg-white p-3 text-sm leading-relaxed outline-none focus-visible:border-[#B4232D] focus-visible:ring-2 focus-visible:ring-[#B4232D]/20 disabled:bg-slate-50" />
        <p className={META}>{text.length}/{MAX_ANSWER} ký tự</p>
        {answer.isError && <Alert variant="destructive">{getErrorMessage(answer.error, "Không chấm được câu trả lời. Vui lòng thử lại.")}</Alert>}
        <Button type="submit" className={PRIMARY_CTA} disabled={!text.trim() || answer.isPending}>
          <Send aria-hidden="true" />{answer.isPending ? "AI đang chấm…" : "Gửi"}
        </Button>
      </form> : <>
        <QuestionReview question={current} />
        <Button className={PRIMARY_CTA} onClick={next}>
          {done < total ? <>Câu tiếp<ArrowRight aria-hidden="true" /></> : <>Xem phần kết thúc<ArrowRight aria-hidden="true" /></>}
        </Button>
      </>}
    </section> : <section aria-labelledby="practice-finish" className={`${ITEM_CARD} space-y-3 p-5`}>
      <h2 id="practice-finish" className={SECTION_TITLE}>Bạn đã trả lời đủ {total} câu</h2>
      <p className={META}>Kết thúc để xem điểm trung bình và tóm tắt điểm mạnh, điểm yếu.</p>
      {finish.isError && <Alert variant="destructive">{getErrorMessage(finish.error, "Không kết thúc được buổi luyện. Vui lòng thử lại.")}</Alert>}
      <Button className={PRIMARY_CTA} disabled={finish.isPending} onClick={() => finish.mutate()}>
        <Flag aria-hidden="true" />{finish.isPending ? "AI đang tổng kết…" : "Kết thúc và xem kết quả"}
      </Button>
    </section>}
  </>;
}

function QuestionReview({ question }: { question: PracticeQuestion }) {
  return <div className="space-y-3">
    {question.answer && <div>
      <p className="text-sm font-semibold text-[#475569]">Câu trả lời của bạn</p>
      <p className="whitespace-pre-line [overflow-wrap:anywhere] text-sm leading-relaxed text-[#334155]">{question.answer}</p>
    </div>}
    {question.score !== null && <p className="flex items-center gap-2 text-sm font-semibold text-[#475569]">
      Điểm<span className={`${BADGE} ${scoreTone(question.score)} text-sm`}>{question.score}/10</span>
    </p>}
    {question.feedback && <div>
      <p className="text-sm font-semibold text-[#475569]">Nhận xét</p>
      <p className="whitespace-pre-line [overflow-wrap:anywhere] text-sm leading-relaxed text-[#334155]">{question.feedback}</p>
    </div>}
    {question.suggestion && <div className="rounded-xl bg-[#F6F7FA] p-3">
      <p className="text-sm font-semibold text-[#475569]">Gợi ý câu trả lời tốt hơn</p>
      <p className="whitespace-pre-line [overflow-wrap:anywhere] text-sm leading-relaxed text-[#334155]">{question.suggestion}</p>
    </div>}
  </div>;
}

function PracticeResult({ practice }: { practice: Practice }) {
  return <>
    <header className="space-y-1">
      <div className="flex items-center gap-2">
        <h1 className="text-2xl font-semibold text-[#051A53]">{practice.jobTitle}</h1>
        <span className={`${BADGE} ${PRACTICE_STATUS.DONE.tone}`}>{PRACTICE_STATUS.DONE.label}</span>
      </div>
      <p className={META}>Kết quả buổi luyện phỏng vấn</p>
    </header>

    <section aria-labelledby="practice-overall" className={`${ITEM_CARD} space-y-3 p-5`}>
      <h2 id="practice-overall" className={SECTION_TITLE}>Điểm trung bình: {practice.overallScore}/10</h2>
      {practice.summary && <p className="whitespace-pre-line [overflow-wrap:anywhere] text-sm leading-relaxed text-[#334155]">{practice.summary}</p>}
    </section>

    <section aria-labelledby="practice-detail" className="space-y-3">
      <h2 id="practice-detail" className={SECTION_TITLE}>Chi tiết từng câu</h2>
      {practice.questions.map(q => <article key={q.id} className={`${ITEM_CARD} space-y-3 p-5`}>
        <div className="flex items-center gap-2">
          <span className={META}>Câu {q.order}</span>
          <span className={`${BADGE} ${TONE.info}`}>{TYPE_LABEL[q.type]}</span>
        </div>
        <h3 className="font-semibold leading-relaxed [overflow-wrap:anywhere] text-[#051A53]">{q.question}</h3>
        <QuestionReview question={q} />
      </article>)}
    </section>

    <Link href="/candidate/interview-practice" className={`${SECONDARY_CTA} inline-flex items-center rounded-lg border`}>Luyện buổi khác</Link>
  </>;
}
