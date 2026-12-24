"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import { chatService } from "@/services/chat.service";

// Khoá gắn với id người đăng nhập để tài khoản khác trong cùng tab không đọc nhầm dữ liệu.
export const chatKey = (userId: string | undefined) => ["chat", userId ?? null] as const;
export const chatMessagesKey = (userId: string | undefined, id: string) => [...chatKey(userId), "messages", id] as const;

export function useConversations() {
  const userId = useAuthStore(state => state.user?.id);
  return useQuery({ queryKey: [...chatKey(userId), "list"], queryFn: chatService.list, enabled: Boolean(userId) });
}

export function useChatMessages(id: string | null) {
  const userId = useAuthStore(state => state.user?.id);
  return useQuery({
    queryKey: chatMessagesKey(userId, id ?? ""),
    queryFn: () => chatService.messages(id!),
    enabled: Boolean(userId && id),
    // Phiên luyện có thể được làm tiếp ở trang Luyện phỏng vấn nên luôn đọc lại khi mở.
    refetchOnMount: "always",
  });
}

export function useCreateConversation() {
  const client = useQueryClient();
  const userId = useAuthStore(state => state.user?.id);
  return useMutation({
    mutationFn: chatService.create,
    onSuccess: () => {
      client.invalidateQueries({ queryKey: [...chatKey(userId), "list"] });
      client.invalidateQueries({ queryKey: ["ai", userId ?? null, "status"] });
    },
  });
}

export function useRestartInterview(id: string) {
  const client = useQueryClient();
  const userId = useAuthStore(state => state.user?.id);
  return useMutation({
    mutationFn: () => chatService.restart(id),
    // Cả khi lỗi: máy chủ có thể đã làm xong dù mất kết nối.
    onSettled: () => {
      client.invalidateQueries({ queryKey: ["ai", userId ?? null, "status"] });
      client.invalidateQueries({ queryKey: ["interview-practice", userId ?? null] });
      return client.invalidateQueries({ queryKey: chatKey(userId) });
    },
  });
}
