"use client";

import * as React from "react";
import { useQueryClient } from "@tanstack/react-query";
import { Flag, RotateCcw, Send, Square } from "lucide-react";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { Textarea } from "@/app/components/ui/textarea";
import { ChatMarkdown } from "@/app/components/assistant/markdown";
import { ConfirmDialog } from "@/app/components/job/confirm-dialog";
import { META, PRIMARY_CTA, SECONDARY_CTA } from "@/app/components/profile/display";
import { useAuthStore } from "@/hooks/use-auth-store";
import { chatKey, chatMessagesKey, useChatMessages, useCreateConversation, useRestartInterview } from "@/hooks/use-chat";
import { useFinishPractice, usePractice } from "@/hooks/use-interview-practice";
import { getErrorMessage } from "@/services/api";
import { chatService, type ChatMessage, type ChatMode } from "@/services/chat.service";

const SUGGESTIONS = [
  "Mình nên học gì để làm Java Backend?",
  "Kỹ năng nào của mình nên cải thiện trước?",
  "CV của sinh viên mới ra trường nên có gì?",
  "Chuẩn bị phỏng vấn thực tập như thế nào?",
];
const MAX_LENGTH = 4000;

interface Props {
  /** null: hội thoại mới, được tạo khi gửi tin đầu tiên. */
  chatId: string | null;
  mode: ChatMode;
  practiceId: string | null;
  disabled: boolean;
  onCreated: (id: string) => void;
}

export function ChatPane({ chatId, mode, practiceId, disabled, onCreated }: Props) {
  const client = useQueryClient();
  const userId = useAuthStore(state => state.user?.id);
  const history = useChatMessages(chatId);
  const create = useCreateConversation();
  const [text, setText] = React.useState("");
  const [pending, setPending] = React.useState<{ question: string; answer: string } | null>(null);
  const [error, setError] = React.useState<unknown>(null);
  // Hội thoại đã tạo nhưng tin đầu bị lỗi: gửi lại vào đúng hội thoại đó.
  const createdId = React.useRef<string | null>(null);
  const request = React.useRef<AbortController | null>(null);
  const mounted = React.useRef(true);
  const log = React.useRef<HTMLDivElement>(null);
  const followBottom = React.useRef(true);

  // Rời hội thoại khi đang trả lời thì dừng luôn, phần đã nhận được lưu ở máy chủ.
  React.useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; request.current?.abort(); };
  }, []);

  React.useEffect(() => {
    if (log.current && followBottom.current) log.current.scrollTop = log.current.scrollHeight;
  }, [history.data, pending]);

  const messages = history.data ?? [];
  const last = messages.at(-1);
  const busy = pending !== null;
  const canWrite = mode === "CAREER" || Boolean(last?.questionId);

  const send = async (content: string) => {
    if (!content || busy || disabled) return;
    const controller = new AbortController();
    request.current = controller;
    const before = messages.length;
    let answer = "";
    let id = chatId ?? createdId.current;
    followBottom.current = true;
    setError(null);
    setText("");
    setPending({ question: content, answer });
    const reload = (conversation: string) => client.fetchQuery({
      queryKey: chatMessagesKey(userId, conversation), queryFn: () => chatService.messages(conversation), staleTime: 0,
    });
    try {
      if (!id) {
        id = (await create.mutateAsync({ mode })).id;
        createdId.current = id;
      }
      await chatService.send(id, { content, questionId: last?.questionId ?? undefined }, controller.signal, delta => {
        answer += delta;
        setPending({ question: content, answer });
      });
      await reload(id).catch(() => undefined);
    } catch (e) {
      if (controller.signal.aborted) {
        // Máy chủ lưu phần đã gửi sau khi thấy kết nối bị ngắt, có thể chậm hơn một nhịp: hiện luôn phần đang có.
        if (id && answer) {
          const part = { tokens: null, createdAt: null, questionId: null };
          client.setQueryData<ChatMessage[]>(chatMessagesKey(userId, id), (old = []) => [...old,
            { ...part, id: `stopped-${old.length}`, role: "USER", content },
            { ...part, id: `stopped-${old.length + 1}`, role: "ASSISTANT", content: answer }]);
        } else {
          setText(content);
        }
      } else {
        // Mất mạng sau khi máy chủ đã lưu: đọc lại trước, tin đã có thì không mời gửi lại.
        const saved = id ? await reload(id).catch(() => undefined) : undefined;
        if (!saved || saved.length <= before) {
          setText(content);
          setError(e);
        }
        answer = saved && saved.length > before ? "saved" : "";
      }
    }
    request.current = null;
    setPending(null);
    client.invalidateQueries({ queryKey: [...chatKey(userId), "list"] });
    client.invalidateQueries({ queryKey: ["ai", userId ?? null, "status"] });
    client.invalidateQueries({ queryKey: ["interview-practice", userId ?? null] });
    if (!chatId && id && answer && mounted.current) onCreated(id);
  };

  const submit = (event: React.FormEvent) => { event.preventDefault(); void send(text.trim()); };

  return <section aria-label="Nội dung trò chuyện"
    className="flex h-[calc(100dvh-16rem)] min-h-[480px] flex-col rounded-xl border border-[#E2E8F0] bg-white shadow-[0_2px_8px_rgb(15_23_42/0.04)]">
    {mode === "INTERVIEW" && chatId && practiceId && <RestartInterview chatId={chatId} practiceId={practiceId} disabled={busy || disabled} onRestarted={() => { setText(""); setError(null); }} />}
    <div ref={log} role="log" aria-label="Tin nhắn" aria-busy={busy} tabIndex={0} className="flex-1 space-y-4 overflow-y-auto p-4"
      onScroll={event => {
        const box = event.currentTarget;
        followBottom.current = box.scrollHeight - box.scrollTop - box.clientHeight < 60;
      }}>
      {chatId && history.isPending && <p role="status" className={META}>Đang tải…</p>}
      {history.isError && <Alert variant="destructive">{getErrorMessage(history.error, "Không tải được hội thoại.")}</Alert>}
      {mode === "CAREER" && !busy && messages.length === 0 && !history.isError && !(chatId && history.isPending) && <div className="space-y-3 py-6 text-center">
        <p className="text-lg font-semibold text-[#051A53]">Bạn muốn hỏi gì?</p>
        <ul className="mx-auto flex max-w-2xl flex-wrap justify-center gap-2">
          {SUGGESTIONS.map(question => <li key={question}>
            <Button variant="outline" disabled={disabled} onClick={() => void send(question)} className={`${SECONDARY_CTA} h-auto whitespace-normal py-2 text-left`}>{question}</Button>
          </li>)}
        </ul>
      </div>}
      {messages.map(m => <Bubble key={m.id} role={m.role} content={m.content} />)}
      {pending && <>
        <Bubble role="USER" content={pending.question} />
        {pending.answer ? <Bubble role="ASSISTANT" content={pending.answer} />
          : <p role="status" className={META}>{mode === "INTERVIEW" ? "AI đang chấm câu trả lời…" : "Trợ lý đang trả lời…"}</p>}
      </>}
      {mode === "INTERVIEW" && practiceId && last && !last.questionId && !busy && <InterviewEnd practiceId={practiceId} onFinished={() => void history.refetch()} />}
    </div>

    {canWrite && !history.isError && <form onSubmit={submit} className="space-y-2 border-t border-[#E2E8F0] p-3">
      {error !== null && <Alert variant="destructive">{getErrorMessage(error, "Không gửi được tin nhắn. Vui lòng thử lại.")}</Alert>}
      <div className="flex items-end gap-2">
        <Textarea aria-label={mode === "CAREER" ? "Câu hỏi của bạn" : "Câu trả lời của bạn"} rows={2} maxLength={MAX_LENGTH} value={text}
          disabled={disabled} onChange={event => setText(event.target.value)}
          placeholder={mode === "CAREER" ? "Hỏi về nghề nghiệp, học tập, tuyển dụng…" : "Trả lời như đang phỏng vấn thật: bối cảnh, bạn đã làm gì, kết quả ra sao…"}
          onKeyDown={event => {
            // isComposing: Enter đang chốt dấu của bộ gõ tiếng Việt.
            if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) submit(event);
          }}
          className="max-h-40 min-h-11 flex-1" />
        {/* Bài phỏng vấn được chấm trọn một lượt nên không có gì để dừng. */}
        {busy && mode === "CAREER"
          ? <Button type="button" variant="outline" className={SECONDARY_CTA} onClick={() => request.current?.abort()}><Square aria-hidden="true" />Dừng</Button>
          : <Button type="submit" className={PRIMARY_CTA} disabled={!text.trim() || busy || disabled}><Send aria-hidden="true" />Gửi</Button>}
      </div>
      <p className={META}>Enter để gửi, Shift + Enter để xuống dòng. AI có thể trả lời sai, hãy kiểm tra lại thông tin quan trọng.</p>
    </form>}
  </section>;
}

function Bubble({ role, content }: Pick<ChatMessage, "role" | "content">) {
  const mine = role === "USER";
  return <div className={mine ? "flex justify-end" : "flex"}>
    <div className={`max-w-[85%] rounded-xl px-4 py-2.5 text-sm leading-relaxed ${mine ? "bg-[#FFF1F2] text-[#18233A]" : "bg-[#F6F7FA] text-[#334155]"}`}>
      <span className="sr-only">{mine ? "Bạn: " : "Trợ lý: "}</span>
      {mine ? <p className="whitespace-pre-line [overflow-wrap:anywhere]">{content}</p> : <ChatMarkdown>{content}</ChatMarkdown>}
    </div>
  </div>;
}

/** Buổi chưa kết thúc: bỏ các câu đã trả lời, AI hỏi 5 câu mới. */
function RestartInterview({ chatId, practiceId, disabled, onRestarted }: { chatId: string; practiceId: string; disabled: boolean; onRestarted: () => void }) {
  const practice = usePractice(practiceId);
  const restart = useRestartInterview(chatId);
  const [confirming, setConfirming] = React.useState(false);
  if (practice.data?.status !== "IN_PROGRESS") return null;
  return <div className="space-y-2 border-b border-[#E2E8F0] px-3 py-2">
    <div className="flex justify-end">
      <Button type="button" variant="outline" className={SECONDARY_CTA} disabled={disabled || restart.isPending} onClick={() => setConfirming(true)}>
        <RotateCcw aria-hidden="true" />Luyện lại từ đầu</Button>
    </div>
    {restart.isError && <Alert variant="destructive">{getErrorMessage(restart.error, "Chưa luyện lại được. Vui lòng thử lại.")}</Alert>}
    {confirming && <ConfirmDialog destructive title="Luyện lại từ đầu?" confirmLabel="Luyện lại" pending={restart.isPending}
      description="Câu trả lời và điểm của buổi đang dở sẽ bị xoá, không khôi phục được. AI sẽ hỏi 5 câu mới, tốn 1 lượt AI."
      onCancel={() => setConfirming(false)}
      onConfirm={() => restart.mutate(undefined, { onSuccess: onRestarted, onSettled: () => setConfirming(false) })} />}
  </div>;
}

/** Đã trả lời đủ câu. Phiên chưa DONE nghĩa là bước tổng kết bị lỗi hoặc hết lượt: cho thử lại. */
function InterviewEnd({ practiceId, onFinished }: { practiceId: string; onFinished: () => void }) {
  const practice = usePractice(practiceId);
  const finish = useFinishPractice(practiceId);
  if (practice.data?.status !== "IN_PROGRESS") return null;
  return <div className="space-y-2">
    {finish.isError && <Alert variant="destructive">{getErrorMessage(finish.error, "Chưa tổng kết được. Vui lòng thử lại.")}</Alert>}
    <Button className={PRIMARY_CTA} disabled={finish.isPending} onClick={() => finish.mutate(undefined, { onSuccess: onFinished })}>
      <Flag aria-hidden="true" />{finish.isPending ? "AI đang tổng kết…" : "Xem tổng kết"}
    </Button>
  </div>;
}
