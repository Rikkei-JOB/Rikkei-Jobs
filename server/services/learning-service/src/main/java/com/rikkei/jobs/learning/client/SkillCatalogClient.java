package com.rikkei.jobs.learning.client;

import java.util.Map;
import java.util.UUID;

/**
 * Client đọc danh mục kỹ năng công khai từ profile-service để đổi {@code skillId} sang mã và tên hiển thị.
 * Không thử lại; mọi lỗi đều chuyển thành {@code LearningException(EXTERNAL_UNAVAILABLE)}.
 */
public interface SkillCatalogClient {

    /**
     * Gọi {@code GET /skills}, trả bảng ánh xạ {@code id -> CatalogSkill} giữ thứ tự phần tử.
     * Mọi lỗi mạng, timeout, status không phải 2xx hoặc dữ liệu sai định dạng đều ném
     * {@code LearningException(EXTERNAL_UNAVAILABLE)}.
     */
    Map<UUID, CatalogSkill> catalog();
}
