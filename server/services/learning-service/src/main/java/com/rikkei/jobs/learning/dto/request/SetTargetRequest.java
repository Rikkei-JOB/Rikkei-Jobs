package com.rikkei.jobs.learning.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import java.util.UUID;

/**
 * Yêu cầu đặt mục tiêu của ứng viên: chọn vị trí mẫu ({@code positionId}) hoặc một JD ({@code jobId}),
 * không chọn cả hai và không bỏ trống cả hai.
 */
public record SetTargetRequest(UUID positionId, UUID jobId) {

    @JsonIgnore
    @AssertTrue(message = "Chỉ chọn đúng một trong positionId hoặc jobId")
    public boolean isExactlyOneTarget() {
        return (positionId != null) ^ (jobId != null);
    }
}
