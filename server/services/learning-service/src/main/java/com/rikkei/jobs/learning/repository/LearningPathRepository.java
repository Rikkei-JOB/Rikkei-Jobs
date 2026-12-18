package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy vấn lộ trình học của ứng viên. */
public interface LearningPathRepository extends JpaRepository<LearningPath, UUID> {

    /** Kiểm tra ứng viên có lộ trình ở trạng thái chỉ định hay không. */
    boolean existsByUserIdAndStatus(UUID userId, LearningPathStatus status);

    /** Tìm lộ trình của ứng viên theo trạng thái (mỗi người chỉ có tối đa một lộ trình ACTIVE). */
    Optional<LearningPath> findByUserIdAndStatus(UUID userId, LearningPathStatus status);

    /** Tối đa 50 lộ trình của ứng viên theo trạng thái, mới lưu trữ nhất trước (đồng hạng thì mới tạo trước). */
    List<LearningPath> findTop50ByUserIdAndStatusOrderByArchivedAtDescCreatedAtDesc(
            UUID userId, LearningPathStatus status);
}
