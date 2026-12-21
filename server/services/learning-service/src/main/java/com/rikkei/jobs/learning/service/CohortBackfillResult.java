package com.rikkei.jobs.learning.service;

/**
 * Kết quả một lượt bù cohort.
 *
 * @param synced số ứng viên đã được bù
 * @param failed số ứng viên gặp lỗi khi gọi profile-service (khác với "chưa có hồ sơ", không tính là lỗi)
 */
public record CohortBackfillResult(int synced, int failed) {
}
