package com.rikkei.jobs.assessment.client;

import java.util.List;

/**
 * Ghi nhật ký thay đổi của ADMIN vào change_logs của profile-service (NT-12), để màn Lịch sử thay đổi gom một chỗ.
 * Lỗi ném {@link com.rikkei.jobs.assessment.config.ExternalUnavailableException}: thay đổi chưa ghi được nhật ký
 * thì rollback, không lưu thay đổi không có dấu vết.
 */
public interface ChangeLogClient {

    /** Một trường đổi giá trị; null là chưa có (tạo mới) hoặc không còn (xoá). */
    record Change(String field, String oldValue, String newValue) { }

    void record(String entityId, String reason, List<Change> changes, String bearerToken);
}
