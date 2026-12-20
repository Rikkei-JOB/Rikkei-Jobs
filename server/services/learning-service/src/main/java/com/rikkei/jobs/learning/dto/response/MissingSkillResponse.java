package com.rikkei.jobs.learning.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

/** Kỹ năng còn thiếu của ứng viên so với mục tiêu; {@code gap} là khoảng thiếu. */
public record MissingSkillResponse(UUID skillId, String name, BigDecimal gap) {
}
