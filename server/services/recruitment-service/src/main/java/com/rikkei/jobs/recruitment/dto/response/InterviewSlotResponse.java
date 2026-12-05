package com.rikkei.jobs.recruitment.dto.response;
import java.util.*;
import java.time.*;
public record InterviewSlotResponse(UUID id, UUID roundId, UUID proposalId, Instant startAt, Instant endAt, String status,
    UUID createdBy, Instant cancelledAt, UUID cancelledBy, String cancelReason, UUID replacedBy) {
    public InterviewSlotResponse(UUID id, UUID roundId, UUID proposalId, Instant startAt, Instant endAt, String status) {
        this(id,roundId,proposalId,startAt,endAt,status,null,null,null,null,null);
    }
}
