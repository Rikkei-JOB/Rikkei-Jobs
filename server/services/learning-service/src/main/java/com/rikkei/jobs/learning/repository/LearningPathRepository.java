package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy vấn lộ trình học của ứng viên. */
public interface LearningPathRepository extends JpaRepository<LearningPath, UUID> {

    /** Kiểm tra ứng viên có lộ trình ở trạng thái chỉ định hay không. */
    boolean existsByUserIdAndStatus(UUID userId, LearningPathStatus status);
}
