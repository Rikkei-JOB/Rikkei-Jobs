package com.rikkei.jobs.profile.repository.admin;

import com.rikkei.jobs.profile.entity.admin.ScoreAdjustment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ScoreAdjustmentRepository extends JpaRepository<ScoreAdjustment, UUID> {

    List<ScoreAdjustment> findAllByUserIdAndRemovedAtIsNull(UUID userId);

    Optional<ScoreAdjustment> findByUserIdAndSkillIdAndRemovedAtIsNull(UUID userId, UUID skillId);

    List<ScoreAdjustment> findAllByUserIdAndSkillIdOrderByCreatedAtDescIdAsc(UUID userId, UUID skillId);
}
