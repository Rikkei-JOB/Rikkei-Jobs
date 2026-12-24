package com.rikkei.jobs.assessment.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Điểm và nhận xét của mentor cho một tiêu chí đánh giá. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScoreInput {

    @NotNull(message = "Mã tiêu chí không được để trống")
    private UUID criterionId;

    /** Null khi phiếu nháp mới có nhận xét, chưa chấm điểm. */
    @Min(value = 0, message = "Điểm tiêu chí phải từ 0 đến 100")
    @Max(value = 100, message = "Điểm tiêu chí phải từ 0 đến 100")
    private Integer score;

    private String comment;
}
