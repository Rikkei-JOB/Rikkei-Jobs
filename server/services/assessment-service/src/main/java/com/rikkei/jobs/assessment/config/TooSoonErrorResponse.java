package com.rikkei.jobs.assessment.config;

import java.util.Map;

/**
 * Phản hồi lỗi 409 khi ứng viên gửi tự đánh giá quá sớm.
 * Trường {@code nextAllowedAt} được lặp ở cả cấp ngoài và trong {@code errors}
 * vì frontend chỉ giữ trường {@code errors}.
 */
public record TooSoonErrorResponse(
        String code,
        String message,
        Map<String, String> errors,
        String nextAllowedAt) {
}
