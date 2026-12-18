package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.LearningPathStepId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy vấn các bước của lộ trình học. */
public interface LearningPathStepRepository extends JpaRepository<LearningPathStep, LearningPathStepId> {

    /** Các bước của một lộ trình, theo thứ tự học tăng dần. */
    List<LearningPathStep> findByPathIdOrderByStepOrder(UUID pathId);

    /** Các bước của nhiều lộ trình cùng lúc (không đảm bảo thứ tự), để tránh truy vấn từng lộ trình. */
    List<LearningPathStep> findByPathIdIn(Collection<UUID> pathIds);
}
