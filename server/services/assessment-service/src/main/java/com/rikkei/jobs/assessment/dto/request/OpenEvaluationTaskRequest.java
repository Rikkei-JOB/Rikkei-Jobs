package com.rikkei.jobs.assessment.dto.request;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Mở phiếu của một việc cần đánh giá: thực tập dùng userId + batchId, phỏng vấn dùng interviewRoundId. */
public record OpenEvaluationTaskRequest(
        @NotNull(message = "Bối cảnh đánh giá không được để trống") EvaluationContext context,
        UUID userId,
        String batchId,
        UUID interviewRoundId,
        UUID templateId) {}
