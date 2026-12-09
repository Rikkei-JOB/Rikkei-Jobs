package com.rikkei.jobs.recruitment.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record ManageInterviewSlotsRequest(@NotNull UUID mutationId, UUID expectedMutationId, UUID expectedScheduleId,
    @NotNull @Size(max=5) List<@NotNull @Valid Slot> slots, @Size(max=1000) String reason, boolean confirmEmpty) {
    public record Slot(UUID id,@NotNull OffsetDateTime startAt,@NotNull OffsetDateTime endAt) {}
}
