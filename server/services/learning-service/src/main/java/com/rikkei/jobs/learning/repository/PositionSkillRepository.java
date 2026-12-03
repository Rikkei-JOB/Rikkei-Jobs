package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.PositionSkill;
import com.rikkei.jobs.learning.entity.PositionSkillId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PositionSkillRepository extends JpaRepository<PositionSkill, PositionSkillId> {

    /** Lấy danh sách kỹ năng yêu cầu của một vị trí mục tiêu. */
    List<PositionSkill> findByPositionId(UUID positionId);

    /** Đếm số kỹ năng yêu cầu của từng vị trí mục tiêu; mỗi phần tử là {@code [UUID positionId, Long count]}. */
    @Query("select p.positionId, count(p) from PositionSkill p group by p.positionId")
    List<Object[]> countSkillsByPosition();
}
