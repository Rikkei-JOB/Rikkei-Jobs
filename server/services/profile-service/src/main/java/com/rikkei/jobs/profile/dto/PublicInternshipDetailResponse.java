package com.rikkei.jobs.profile.dto;

import static com.rikkei.jobs.profile.util.PublicContactRedactor.redact;

import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.profile.dto.InternshipDetailResponse.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

/** Whitelist for anonymous token readers. No contact or owner identifiers. */
public record PublicInternshipDetailResponse(
    UUID id,
    String batchId,
    String batchName,
    String groupName,
    String topicName,
    String mentorName,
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
  public PublicInternshipDetailResponse {
    batchId = redact(batchId);
    batchName = redact(batchName);
    groupName = redact(groupName);
    topicName = redact(topicName);
    mentorName = redact(mentorName);
    tasks =
        new PageResponse<>(
            tasks.items().stream()
                .map(
                    t ->
                        new AcceptedTask(
                            t.id(), redact(t.title()), t.acceptedScore(), t.acceptedAt()))
                .toList(),
            tasks.total(),
            tasks.page(),
            tasks.size());
    mentorFeedback =
        new MentorFeedback(
            mentorFeedback.status(),
            mentorFeedback.items().stream()
                .map(
                    c ->
                        new MentorComment(
                            redact(c.mentorName()), redact(c.overallComment()), c.submittedAt()))
                .toList());
  }

  public static PublicInternshipDetailResponse from(InternshipDetailResponse d, String mentorName) {
    return new PublicInternshipDetailResponse(
        d.id(),
        d.batchId(),
        d.batchName(),
        d.groupName(),
        d.topicName(),
        mentorName,
        d.startDate(),
        d.endDate(),
        d.finalScore(),
        d.status(),
        d.verifiedSource(),
        d.syncedAt(),
        d.summary(),
        d.weeklyAcceptedTasks(),
        d.tasks(),
        d.mentorFeedback());
  }

  public record Card(
      UUID id,
      String batchId,
      String batchName,
      String groupName,
      String topicName,
      String mentorName,
      LocalDate startDate,
      LocalDate endDate,
      BigDecimal finalScore,
      long acceptedTaskCount,
      String status,
      String verifiedSource,
      Instant syncedAt) {
    public Card {
      batchId = redact(batchId);
      batchName = redact(batchName);
      groupName = redact(groupName);
      topicName = redact(topicName);
      mentorName = redact(mentorName);
    }
  }
}
