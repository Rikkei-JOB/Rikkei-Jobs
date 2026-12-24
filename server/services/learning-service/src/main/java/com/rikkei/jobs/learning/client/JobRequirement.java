package com.rikkei.jobs.learning.client;

import java.util.UUID;

/**
 * Một yêu cầu kỹ năng của JD theo ngôn ngữ của learning-service.
 * {@code mandatory} là cờ kỹ năng bắt buộc (ánh xạ từ trường {@code required} của company-service),
 * khác với {@code required} ở đây là mức điểm yêu cầu tối thiểu (ánh xạ từ {@code minScore} của company-service).
 */
public record JobRequirement(UUID skillId, boolean mandatory, int required) {
}
