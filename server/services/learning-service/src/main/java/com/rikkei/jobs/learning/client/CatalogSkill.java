package com.rikkei.jobs.learning.client;

import java.util.UUID;

/** Một kỹ năng trong danh mục của profile-service; {@code name} đã thay bằng {@code code} nếu rỗng. */
public record CatalogSkill(UUID id, String code, String name) {
}
