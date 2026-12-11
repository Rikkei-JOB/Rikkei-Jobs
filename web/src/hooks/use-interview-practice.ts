"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { interviewPracticeService, type Practice } from "@/services/interview-practice.service";

// Khoá gắn với id người đăng nhập để tài khoản khác trong cùng tab không đọc nhầm dữ liệu.
const root = (userId: string | undefined) => ["interview-practice", userId ?? null] as const;

export function usePracticeHistory() {
  const userId = useAuthStore(state => state.user?.id);
  return useQuery({ queryKey: [...root(userId), "list"], queryFn: interviewPracticeService.history, enabled: Boolean(userId) });
}

export function usePractice(id: string) {
  const userId = useAuthStore(state => state.user?.id);
  return useQuery({ queryKey: [...root(userId), "detail", id], queryFn: () => interviewPracticeService.get(id), enabled: Boolean(userId) });
}

export function useStartPractice() {
  const client = useQueryClient();
  const userId = useAuthStore(state => state.user?.id);
  return useMutation({
    mutationFn: (jobId: string) => interviewPracticeService.start(jobId),
    onSuccess: practice => {
      client.setQueryData([...root(userId), "detail", practice.id], practice);
      client.invalidateQueries({ queryKey: [...root(userId), "list"] });
    },
  });
}

/** Chấm xong chỉ thay đúng câu đó trong cache chi tiết. */
export function useAnswerQuestion(id: string) {
  const client = useQueryClient();
  const userId = useAuthStore(state => state.user?.id);
  return useMutation({
    mutationFn: ({ questionId, answer }: { questionId: string; answer: string }) =>
      interviewPracticeService.answer(id, questionId, answer),
    onSuccess: question => {
      client.setQueryData<Practice>([...root(userId), "detail", id], old =>
        old && { ...old, questions: old.questions.map(q => (q.id === question.id ? question : q)) });
    },
  });
}

export function useFinishPractice(id: string) {
  const client = useQueryClient();
  const userId = useAuthStore(state => state.user?.id);
  return useMutation({
    mutationFn: () => interviewPracticeService.finish(id),
    onSuccess: practice => {
      client.setQueryData([...root(userId), "detail", id], practice);
      client.invalidateQueries({ queryKey: [...root(userId), "list"] });
    },
  });
}
