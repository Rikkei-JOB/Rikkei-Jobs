package com.rikkei.jobs.learning.util;

import java.util.UUID;

/**
 * Một yêu cầu kỹ năng của vị trí mục tiêu.
 *
 * @param required mức điểm tối thiểu cần đạt
 */
public record GapRequirement(UUID skillId, String code, boolean mandatory, int required) {
}
