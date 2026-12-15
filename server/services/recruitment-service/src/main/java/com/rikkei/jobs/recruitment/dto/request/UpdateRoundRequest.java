package com.rikkei.jobs.recruitment.dto.request;

import com.rikkei.jobs.recruitment.entity.InterviewRoundResult;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateRoundRequest(@NotNull InterviewRoundResult result, @Size(max = 50000, message = "Ghi chú vòng phỏng vấn quá dài.") String note, @Size(max = 1000, message = "Lý do chỉnh sửa tối đa 1.000 ký tự.") String reason) {
    public UpdateRoundRequest(InterviewRoundResult result, String note) { this(result, note, null); }
}
