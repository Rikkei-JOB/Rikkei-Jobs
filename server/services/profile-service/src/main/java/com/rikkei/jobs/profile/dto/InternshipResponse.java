package com.rikkei.jobs.profile.dto;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
public record InternshipResponse(UUID id, String batchId, String batchName, String groupName, String topicName,
    String mentorEmail, LocalDate startDate, LocalDate endDate, BigDecimal finalScore, long acceptedTaskCount, Instant syncedAt, BigDecimal provisionalScore) {
    @com.fasterxml.jackson.annotation.JsonProperty public String status(){return finalScore==null?"IN_PROGRESS":"COMPLETED";}
    @com.fasterxml.jackson.annotation.JsonProperty public String verifiedSource(){return "lms-pm";}
}
