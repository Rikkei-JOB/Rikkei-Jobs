package com.rikkei.jobs.assessment.repository;

import com.rikkei.jobs.assessment.entity.EvaluationScore;
import com.rikkei.jobs.assessment.entity.EvaluationScoreId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EvaluationScoreRepository extends JpaRepository<EvaluationScore, EvaluationScoreId> {

    List<EvaluationScore> findByIdEvaluationId(UUID evaluationId);

    List<EvaluationScore> findByIdEvaluationIdIn(Collection<UUID> evaluationIds);

    void deleteByIdEvaluationId(UUID evaluationId);
}
