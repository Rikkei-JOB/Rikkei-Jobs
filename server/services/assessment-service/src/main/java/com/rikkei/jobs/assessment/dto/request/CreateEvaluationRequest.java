package com.rikkei.jobs.assessment.dto.request;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Yêu cầu tạo phiếu đánh giá nháp (DRAFT); mentorId lấy từ JWT của người gọi. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateEvaluationRequest {

    @NotNull(message = "Mã mẫu phiếu không được để trống")
    private UUID templateId;

    @NotNull(message = "Mã ứng viên không được để trống")
    private UUID userId;

    @NotNull(message = "Bối cảnh đánh giá không được để trống")
    private EvaluationContext context;

    private UUID batchId;

    private UUID interviewRoundId;

    private String overallComment;

    @Valid
    private List<@NotNull(message = "Mục điểm tiêu chí không được để trống") @Valid ScoreInput> scores;
}
