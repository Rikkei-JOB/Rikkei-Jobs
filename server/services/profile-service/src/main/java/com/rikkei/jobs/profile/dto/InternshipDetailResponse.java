package com.rikkei.jobs.profile.dto;

import com.rikkei.jobs.common.dto.response.PageResponse;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public record InternshipDetailResponse(
    UUID id,
    String batchId,
    String batchName,
    String groupName,
    String topicName,
    String mentorEmail,
    LocalDate startDate,
    LocalDate endDate,
    BigDecimal finalScore,
    String status,
    String verifiedSource,
    Instant syncedAt,
    Summary summary,
    List<WeeklyAcceptedTasks> weeklyAcceptedTasks,
    PageResponse<AcceptedTask> tasks,
    MentorFeedback mentorFeedback) {
  public record Summary(long acceptedTaskCount, BigDecimal provisionalScore) {}

  public record WeeklyAcceptedTasks(LocalDate weekStart, long acceptedTaskCount) {}

  public record AcceptedTask(UUID id, String title, BigDecimal acceptedScore, Instant acceptedAt) {}

  public record MentorComment(String mentorName, String overallComment, Instant submittedAt) {}

  public record MentorFeedback(String status, List<MentorComment> items) {
    public static MentorFeedback unavailable() {
      return new MentorFeedback("UNAVAILABLE", List.of());
    }
  }
}
