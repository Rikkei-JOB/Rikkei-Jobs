package com.rikkei.jobs.profile.dto;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
public record InternshipResponse(UUID id, String batchId, String batchName, String groupName, String topicName,
    String mentorEmail, LocalDate startDate, LocalDate endDate, BigDecimal finalScore, long acceptedTaskCount, Instant syncedAt) { }
