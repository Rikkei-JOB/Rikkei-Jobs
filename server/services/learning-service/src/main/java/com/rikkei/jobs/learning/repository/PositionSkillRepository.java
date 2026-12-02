package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.PositionSkill;
import com.rikkei.jobs.learning.entity.PositionSkillId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PositionSkillRepository extends JpaRepository<PositionSkill, PositionSkillId> {
}
