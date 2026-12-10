package com.rikkei.jobs.profile.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

/** Phần tử điểm tự khai mà assessment-service gửi sang endpoint nội bộ của profile-service. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record InternalSelfScoreItem(
    @NotNull UUID skillId,
    @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 6) BigDecimal score
) {
    public InternalSelfScoreItem {
        if (skillId == null || score == null || score.signum() < 0
            || score.compareTo(BigDecimal.valueOf(100)) > 0 || score.stripTrailingZeros().scale() > 6) {
            throw new BadRequestException("Kỹ năng và điểm tự khai 0–100 là bắt buộc; điểm tối đa 6 chữ số thập phân.");
        }
    }

    public SelfSkillRequest toSelfSkillRequest() {
        return new SelfSkillRequest(skillId, score);
    }
}
