package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy vấn bảng ánh xạ kỹ năng sang khoá học LMS. */
public interface SkillCourseMappingRepository extends JpaRepository<SkillCourseMapping, UUID> {

    /** Lấy toàn bộ ánh xạ khoá học ứng với tập kỹ năng cho trước. */
    List<SkillCourseMapping> findBySkillIdIn(Collection<UUID> skillIds);

    /** Tìm ánh xạ theo cặp mã khoá học LMS và mã kỹ năng. */
    Optional<SkillCourseMapping> findByLmsCourseIdAndSkillId(String lmsCourseId, UUID skillId);
}
