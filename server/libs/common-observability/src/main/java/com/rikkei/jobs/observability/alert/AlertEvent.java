package com.rikkei.jobs.observability.alert;

import java.time.Instant;

/**
 * Một lỗi 5xx cần báo.
 *
 * @param method  HTTP method
 * @param path    đường dẫn đã gom nhóm (mẫu route, ví dụ /jobs/{jobId}) để gộp lỗi trùng; không có query string
 * @param status  mã HTTP trả về
 * @param at      thời điểm xảy ra
 * @param error   tên lớp và thông điệp lỗi, có thể null
 * @param traceId trace id để tìm log, có thể null
 */
public record AlertEvent(String method, String path, int status, Instant at, String error, String traceId) {
}
