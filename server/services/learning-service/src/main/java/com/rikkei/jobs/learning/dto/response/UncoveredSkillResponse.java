package com.rikkei.jobs.learning.dto.response;

/** Kỹ năng thiếu nhưng không được xếp vào bước nào, kèm lý do. */
public record UncoveredSkillResponse(SkillRefResponse skill, UncoveredReason reason) {
}
