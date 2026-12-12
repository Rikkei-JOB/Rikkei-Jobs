package com.rikkei.jobs.learning.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Yêu cầu ghi danh một khoá học LMS gắn với kỹ năng mục tiêu của ứng viên. */
public record EnrollRequest(
        @NotBlank(message = "Mã khoá học không được để trống")
        @Size(max = 100, message = "Mã khoá học tối đa 100 ký tự")
        String lmsCourseId,
        @NotNull(message = "Kỹ năng không được để trống")
        UUID skillId) {
}
