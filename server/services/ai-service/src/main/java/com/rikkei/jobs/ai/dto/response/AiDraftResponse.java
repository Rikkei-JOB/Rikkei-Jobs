package com.rikkei.jobs.ai.dto.response;

import com.rikkei.jobs.ai.entity.AiDraft;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AiDraftResponse(UUID id, UUID cvId, AiDraft.Section section, UUID projectId, UUID jobId, String output,
                              List<AiDraft.Warning> warnings, AiDraft.Status status, Instant createdAt) {

    public static AiDraftResponse of(AiDraft d) {
        return new AiDraftResponse(d.getId(), d.getCvId(), d.getSection(), d.getProjectId(), d.getTargetJobId(),
                d.getOutput(), d.getWarnings(), d.getStatus(), d.getCreatedAt());
    }
}
