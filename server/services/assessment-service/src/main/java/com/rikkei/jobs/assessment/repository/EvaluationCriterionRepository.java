package com.rikkei.jobs.assessment.repository;

import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EvaluationCriterionRepository extends JpaRepository<EvaluationCriterion, UUID> {

    List<EvaluationCriterion> findByTemplateId(UUID templateId);

    List<EvaluationCriterion> findByTemplateIdIn(Collection<UUID> templateIds);

    void deleteByTemplateId(UUID templateId);
}
