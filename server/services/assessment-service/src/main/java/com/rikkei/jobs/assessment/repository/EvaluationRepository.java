package com.rikkei.jobs.assessment.repository;

import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EvaluationRepository extends JpaRepository<Evaluation, UUID> {

    List<Evaluation> findByUserIdAndStatusOrderBySubmittedAtDesc(UUID userId, EvaluationStatus status);
}
