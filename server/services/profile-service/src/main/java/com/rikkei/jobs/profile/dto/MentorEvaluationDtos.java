package com.rikkei.jobs.profile.dto;

import com.rikkei.jobs.profile.dto.InternshipDetailResponse.AcceptedTask;
import com.rikkei.jobs.profile.entity.SkillLevel;
import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** DTO nội bộ phục vụ màn đánh giá của mentor (DG-04). */
public final class MentorEvaluationDtos {
    private MentorEvaluationDtos() {}

    public record MentorLookup(@NotBlank String mentorEmail) {}
    public record MentorInternship(UUID userId, String batchId, String batchName, String topicName, LocalDate endDate) {}
    public record SkillSummary(String code, String name, BigDecimal score, SkillLevel level) {}
    public record InternshipSummary(String batchId, String batchName, String topicName, long taskCount,
                                    List<AcceptedTask> tasks) {}
    public record CandidateSummary(List<SkillSummary> skills, InternshipSummary internship) {}
}
