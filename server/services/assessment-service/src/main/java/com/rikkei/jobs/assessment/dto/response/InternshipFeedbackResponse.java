package com.rikkei.jobs.assessment.dto.response;

import java.time.Instant;
import java.util.List;

public record InternshipFeedbackResponse(String status, List<Comment> items) {
  public record Comment(String mentorName, String overallComment, Instant submittedAt) {}
}
