package com.rikkei.jobs.learning.client;

import java.util.List;
import java.util.UUID;

/**
 * Yêu cầu kỹ năng của một JD lấy từ company-service.
 * Trong mỗi phần tử của {@code skills}, {@code mandatory} biểu thị kỹ năng bắt buộc hay ưu tiên,
 * còn {@code required} là mức điểm yêu cầu (đã đổi tên từ {@code required}/{@code minScore} của company-service).
 */
public record JobRequirements(UUID jobId, String title, List<JobRequirement> skills) {
}
