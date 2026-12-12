package com.rikkei.jobs.assessment.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/** Điểm tự đánh giá và ghi chú tuỳ chọn của ứng viên cho một kỹ năng. */
public record SelfAssessmentScoreRequest(
        @NotNull(message = "Chọn kỹ năng")
        UUID skillId,

        @NotNull(message = "Nhập điểm")
        @DecimalMin(value = "0", message = "Điểm từ 0 đến 100")
        @DecimalMax(value = "100", message = "Điểm từ 0 đến 100")
        @Digits(integer = 3, fraction = 0, message = "Điểm phải là số nguyên")
        BigDecimal score,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String note) {
}
