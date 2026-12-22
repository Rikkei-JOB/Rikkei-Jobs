package com.rikkei.jobs.learning.dto.response;

import java.util.UUID;

/** Kỹ năng bị thiếu nhiều nhất cùng số ứng viên đang thiếu. */
public record TopMissingSkillResponse(UUID skillId, String name, long candidateCount) {
}
