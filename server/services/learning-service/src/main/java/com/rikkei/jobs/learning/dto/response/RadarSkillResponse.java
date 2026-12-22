package com.rikkei.jobs.learning.dto.response;

import java.math.BigDecimal;

/** Một kỹ năng trong radar hai lớp: điểm hiện tại so với mức yêu cầu của mục tiêu. */
public record RadarSkillResponse(SkillRefResponse skill, BigDecimal current, int required) {
}
