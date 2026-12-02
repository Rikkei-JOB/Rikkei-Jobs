package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.entity.TargetType;
import java.util.UUID;

/**
 * Mục tiêu đã lưu hoặc đang phân tích của ứng viên.
 * {@code type} là {@link TargetType#POSITION} hoặc {@link TargetType#JOB};
 * với {@code JOB}, {@code name} là tiêu đề JD (có thể {@code null} khi JD không còn khả dụng).
 */
public record TargetResponse(TargetType type, UUID id, String name) {
}
