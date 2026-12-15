package com.rikkei.jobs.recruitment.dto.response;

import java.time.Instant;
import java.util.UUID;

/** Nội bộ (DG-04): một vòng phỏng vấn mentor được mời, kèm ứng viên cần đánh giá. */
public record MentorEvaluationRoundResponse(UUID roundId, UUID userId, int roundNo, String roundName,
    String jobTitle, String companyName, Instant scheduledAt) {}
