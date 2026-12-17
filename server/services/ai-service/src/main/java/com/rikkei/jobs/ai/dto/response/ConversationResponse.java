package com.rikkei.jobs.ai.dto.response;

import com.rikkei.jobs.ai.entity.ChatConversation;
import java.time.Instant;
import java.util.UUID;

/** jobId, practiceId chỉ có khi mode = INTERVIEW. */
public record ConversationResponse(UUID id, String title, ChatConversation.Mode mode, UUID jobId, UUID practiceId,
                                   Instant createdAt) {

    public static ConversationResponse of(ChatConversation c) {
        return new ConversationResponse(c.getId(), c.getTitle(), c.getMode(), c.getJobId(), c.getPracticeId(), c.getCreatedAt());
    }
}
