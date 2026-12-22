package com.rikkei.jobs.profile.client;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Đọc mục tiêu nghề nghiệp và danh sách kỹ năng của vị trí mục tiêu từ learning-service.
 *
 * <p>{@link Optional#empty()} nghĩa là learning-service không dùng được; {@code targetType} null là
 * chưa chọn mục tiêu.
 */
public interface LearningTargetClient {

  /**
   * Tra cứu mục tiêu hiện tại của ứng viên.
   *
   * @param userId định danh ứng viên
   * @return {@link Optional#empty()} khi learning-service không dùng được; ngược lại trả mục tiêu
   *     ({@code targetType} null là chưa chọn mục tiêu)
   */
  Optional<LearningTarget> find(UUID userId);

  record LearningTarget(String targetType, String targetName, List<UUID> skillIds) {}
}
