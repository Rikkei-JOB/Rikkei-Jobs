package com.rikkei.jobs.ai.dto.request;

import com.rikkei.jobs.ai.entity.ChatConversation.Mode;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** jobId bắt buộc khi mode = INTERVIEW, để trống khi mode = CAREER. */
public record CreateConversationRequest(@NotNull Mode mode, UUID jobId) {
}
