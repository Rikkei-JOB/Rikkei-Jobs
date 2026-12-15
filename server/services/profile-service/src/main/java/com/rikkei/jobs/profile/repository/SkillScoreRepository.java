package com.rikkei.jobs.profile.repository;

import com.rikkei.jobs.profile.entity.SkillScore;
import com.rikkei.jobs.profile.entity.SkillScoreId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface SkillScoreRepository extends JpaRepository<SkillScore, SkillScoreId> {
    List<SkillScore> findAllByIdUserIdInAndVerifiedScoreIsNotNull(java.util.Collection<UUID> userIds);

    List<SkillScore> findAllByIdUserId(UUID userId);

    boolean existsByIdSkillId(UUID skillId);

    @org.springframework.data.jpa.repository.Query("select distinct s.id.skillId from SkillScore s")
    List<UUID> findUsedSkillIds();

    @Query("select distinct s.id.userId from SkillScore s")
    List<UUID> findDistinctUserIds();
}
