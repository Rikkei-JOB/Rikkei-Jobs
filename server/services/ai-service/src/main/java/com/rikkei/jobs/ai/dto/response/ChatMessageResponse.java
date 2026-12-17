package com.rikkei.jobs.ai.dto.response;

import com.rikkei.jobs.ai.entity.ChatMessage;
import java.time.Instant;
import java.util.UUID;

/**
 * content của trợ lý là markdown. questionId: tin này là câu hỏi phỏng vấn đang chờ trả lời.
 * createdAt null ở tin INTERVIEW: phiên luyện AI-03 không lưu giờ của từng câu.
 */
public record ChatMessageResponse(String id, ChatMessage.Role role, String content, Integer tokens, Instant createdAt,
                                  UUID questionId) {

    public static ChatMessageResponse of(ChatMessage m) {
        return new ChatMessageResponse(m.getId().toString(), m.getRole(), m.getContent(), m.getTokens(), m.getCreatedAt(), null);
    }
}
