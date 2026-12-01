package com.rikkei.jobs.assessment.repository;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EvaluationTemplateRepository extends JpaRepository<EvaluationTemplate, UUID> {

    List<EvaluationTemplate> findByActiveTrueAndContext(EvaluationContext context);

    List<EvaluationTemplate> findByActiveTrue();

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);
}
