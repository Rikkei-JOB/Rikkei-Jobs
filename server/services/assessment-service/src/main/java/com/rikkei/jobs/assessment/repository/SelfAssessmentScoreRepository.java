package com.rikkei.jobs.assessment.repository;

import com.rikkei.jobs.assessment.entity.SelfAssessmentScore;
import com.rikkei.jobs.assessment.entity.SelfAssessmentScoreId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SelfAssessmentScoreRepository extends JpaRepository<SelfAssessmentScore, SelfAssessmentScoreId> {

    List<SelfAssessmentScore> findByIdAssessmentId(UUID assessmentId);
}
