package com.rikkei.jobs.assessment.dto.request;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Hủy một việc cần đánh giá, kể cả khi chưa có phiếu. batchId là mã đợt lms-pm. */
public record CancelEvaluationTaskRequest(
        @NotNull(message = "Bối cảnh đánh giá không được để trống") EvaluationContext context,
        @NotNull(message = "Thực tập sinh không được để trống") UUID userId,
        @NotBlank(message = "Đợt thực tập không được để trống") String batchId,
        @NotBlank(message = "Nhập lý do hủy")
        @Size(max = 500, message = "Lý do hủy tối đa 500 ký tự") String reason) {

    public CancelEvaluationTaskRequest {
        reason = reason == null ? null : reason.strip();
    }
}
