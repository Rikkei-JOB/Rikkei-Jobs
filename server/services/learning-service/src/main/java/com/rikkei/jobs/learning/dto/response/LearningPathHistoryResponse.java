package com.rikkei.jobs.learning.dto.response;

import java.util.List;

/** Lịch sử các lộ trình đã lưu trữ của ứng viên, mới lưu trữ nhất trước. */
public record LearningPathHistoryResponse(List<LearningPathHistoryItemResponse> items) {
}
