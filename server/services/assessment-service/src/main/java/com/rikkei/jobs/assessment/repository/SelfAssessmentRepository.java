package com.rikkei.jobs.assessment.repository;

import com.rikkei.jobs.assessment.entity.SelfAssessment;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SelfAssessmentRepository extends JpaRepository<SelfAssessment, UUID> {

    /** Mẫu đã có bản tự đánh giá thì không đổi được tiêu chí. */
    boolean existsByTemplateId(UUID templateId);

    /** Lần tự đánh giá mới nhất của người dùng. */
    Optional<SelfAssessment> findFirstByUserIdOrderBySubmittedAtDesc(UUID userId);
}
