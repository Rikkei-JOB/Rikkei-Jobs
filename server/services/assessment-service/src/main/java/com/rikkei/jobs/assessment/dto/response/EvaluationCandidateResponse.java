package com.rikkei.jobs.assessment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Tóm tắt người được đánh giá: kỹ năng đã xác thực và task thực tập đã nghiệm thu (DG-04). */
public record EvaluationCandidateResponse(String candidateName, List<Skill> skills, Internship internship) {
    public record Skill(String code, String name, BigDecimal score, String level) {}
    public record Internship(String batchId, String batchName, String topicName, long taskCount, List<Task> tasks) {}
    public record Task(String title, BigDecimal acceptedScore, Instant acceptedAt) {}
}
