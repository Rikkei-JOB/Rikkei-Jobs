package com.rikkei.jobs.recruitment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public record CreateRoundRequest(@NotBlank @Size(max = 255) String name,
    @NotNull UUID interviewerId, Instant scheduledAt, UUID roundId) {
    public CreateRoundRequest(String name, UUID interviewerId, Instant scheduledAt) {
        this(name, interviewerId, scheduledAt, null);
    }
}
