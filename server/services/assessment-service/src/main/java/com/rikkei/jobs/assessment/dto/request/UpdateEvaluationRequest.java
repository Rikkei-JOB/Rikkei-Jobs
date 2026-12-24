package com.rikkei.jobs.assessment.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Yêu cầu cập nhật phiếu đánh giá nháp (DRAFT); thay toàn bộ danh sách điểm và nhận xét chung. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateEvaluationRequest {

    private String overallComment;

    @NotNull(message = "Danh sách điểm tiêu chí không được để trống")
    @Valid
    private List<@NotNull(message = "Mục điểm tiêu chí không được để trống") @Valid ScoreInput> scores;
}
