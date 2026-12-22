"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Plus } from "lucide-react";
import { Alert } from "@/app/components/ui/alert";
import { Tabs, TabsList, TabsTrigger } from "@/app/components/ui/tabs";
import { ChatPane } from "@/app/components/assistant/chat-pane";
import { PracticeJobForm } from "@/app/components/interview-practice/practice-job-form";
import { ITEM_CARD, META, SECTION_TITLE } from "@/app/components/profile/display";
import { useAiStatus } from "@/hooks/use-ai";
import { useConversations, useCreateConversation } from "@/hooks/use-chat";
import { ListLoading, ListError } from "@/app/components/ui/list-feedback";
import type { ChatMode } from "@/services/chat.service";

const dateTime = (iso: string) => new Date(iso).toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });

const assistantHref = (mode: ChatMode, id?: string) => {
  const query = new URLSearchParams({ ...(mode === "INTERVIEW" && { tab: "interview" }), ...(id && { chat: id }) }).toString();
  return `/candidate/assistant${query ? `?${query}` : ""}`;
};

/** AI-04: trợ lý nghề nghiệp. Tab và hội thoại đang mở nằm trên URL nên tải lại trang vẫn ở đúng chỗ. */
export function AssistantView() {
  const router = useRouter();
  const params = useSearchParams();
  const mode: ChatMode = params.get("tab") === "interview" ? "INTERVIEW" : "CAREER";
  const chatId = params.get("chat");
  const conversations = useConversations();
  const create = useCreateConversation();
  const status = useAiStatus().data;
  const items = conversations.data?.filter(c => c.mode === mode) ?? [];

  const startInterview = (jobId: string) => create.mutate({ mode: "INTERVIEW", jobId },
    { onSuccess: c => router.push(assistantHref("INTERVIEW", c.id)) });

  return <div className="mx-auto w-full max-w-6xl space-y-4 px-4 py-6">
    <header className="flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 className="text-2xl font-bold leading-8 text-[#051A53] sm:text-3xl sm:leading-10">Trợ lý AI</h1>
        <p className={META}>Hỏi về định hướng nghề nghiệp, kỹ năng cần học, CV và luyện phỏng vấn.</p>
      </div>
      {status && <p role="status" className="text-sm font-medium text-[#334155]">
        {status.remainingToday > 0 ? <>Còn {status.remainingToday}/{status.dailyLimit} lượt AI hôm nay</>
          : <>Hết lượt AI hôm nay, có lượt mới lúc {dateTime(status.resetAt)}</>}
      </p>}
    </header>
    {status?.enabled === false && <Alert variant="warning">{status.message}</Alert>}

    <Tabs value={mode} onValueChange={value => router.push(assistantHref(value as ChatMode))}>
      <TabsList className="max-w-md">
        <TabsTrigger value="CAREER">Hỏi đáp nghề nghiệp</TabsTrigger>
        <TabsTrigger value="INTERVIEW">Luyện phỏng vấn</TabsTrigger>
      </TabsList>
    </Tabs>

    <div className="grid grid-cols-[minmax(0,1fr)] gap-4 lg:grid-cols-[280px_minmax(0,1fr)]">
      <nav aria-label="Hội thoại" className="space-y-2">
        <Link href={assistantHref(mode)} aria-current={chatId ? undefined : "page"}
          className="flex min-h-11 items-center justify-center gap-2 rounded-lg border border-dashed border-[#64748B] bg-white px-4 text-sm font-medium text-[#334155] hover:border-[#B4232D] hover:text-[#B4232D]">
          <Plus aria-hidden="true" className="size-4" />{mode === "CAREER" ? "Cuộc trò chuyện mới" : "Buổi luyện mới"}
        </Link>
        {conversations.isPending && <ListLoading />}
        {conversations.isError && <ListError error={conversations.error} pending={conversations.isFetching} retry={() => void conversations.refetch()} />}
        {conversations.isSuccess && items.length === 0 && <p className={META}>Chưa có hội thoại nào. Hãy bắt đầu bằng nút phía trên.</p>}
        <ul className="max-h-40 space-y-1 overflow-y-auto lg:max-h-[calc(100dvh-20rem)]">
          {items.map(c => <li key={c.id}>
            <Link href={assistantHref(c.mode, c.id)} aria-current={c.id === chatId ? "page" : undefined}
              className="block rounded-lg px-3 py-2 text-[#334155] hover:bg-white aria-[current=page]:bg-[#FFF1F2] aria-[current=page]:text-[#B4232D]">
              <span className="block truncate text-sm font-medium">{c.title}</span>
              <span className={META}>{dateTime(c.createdAt)}</span>
            </Link>
          </li>)}
        </ul>
      </nav>

      {mode === "INTERVIEW" && !chatId
        ? <section aria-labelledby="assistant-interview" className={`${ITEM_CARD} h-fit space-y-3 p-5`}>
          <h2 id="assistant-interview" className={SECTION_TITLE}>Chọn tin tuyển dụng để luyện</h2>
          <p className={META}>AI hỏi 5 câu theo tin bạn chọn, bạn gõ câu trả lời, AI chấm điểm từng câu rồi tổng kết. Một buổi dùng khoảng 7 lượt AI.</p>
          <PracticeJobForm pending={create.isPending} error={create.error} onStart={startInterview} />
        </section>
        : <ChatPane key={chatId ?? "new"} chatId={chatId} mode={mode} disabled={status?.enabled === false}
          practiceId={items.find(c => c.id === chatId)?.practiceId ?? null}
          onCreated={id => router.replace(assistantHref("CAREER", id))} />}
    </div>
  </div>;
}
