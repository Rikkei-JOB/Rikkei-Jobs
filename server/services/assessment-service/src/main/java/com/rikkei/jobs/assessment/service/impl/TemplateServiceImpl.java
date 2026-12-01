package com.rikkei.jobs.assessment.service.impl;

import com.rikkei.jobs.assessment.dto.response.TemplateResponse;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.mapper.TemplateMapper;
import com.rikkei.jobs.assessment.repository.EvaluationCriterionRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.assessment.service.TemplateService;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Triển khai truy vấn mẫu phiếu đánh giá đang hoạt động kèm tiêu chí. */
@Service
public class TemplateServiceImpl implements TemplateService {

    private final EvaluationTemplateRepository templateRepository;
    private final EvaluationCriterionRepository criterionRepository;
    private final TemplateMapper templateMapper;

    public TemplateServiceImpl(
            @Lazy EvaluationTemplateRepository templateRepository,
            @Lazy EvaluationCriterionRepository criterionRepository,
            TemplateMapper templateMapper) {
        this.templateRepository = templateRepository;
        this.criterionRepository = criterionRepository;
        this.templateMapper = templateMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TemplateResponse> listTemplates(String position, EvaluationContext context) {
        String normalizedPosition = (position == null || position.isBlank()) ? null : position.strip();

        List<EvaluationTemplate> templates = (context != null)
                ? templateRepository.findByActiveTrueAndContext(context)
                : templateRepository.findByActiveTrue();

        List<EvaluationTemplate> filtered = templates.stream()
                .filter(template -> normalizedPosition == null || normalizedPosition.equals(template.getPosition()))
                .sorted(Comparator.comparing(EvaluationTemplate::getId))
                .toList();

        if (filtered.isEmpty()) {
            return List.of();
        }

        List<UUID> templateIds = filtered.stream()
                .map(EvaluationTemplate::getId)
                .toList();

        Map<UUID, List<EvaluationCriterion>> criteriaByTemplate = criterionRepository
                .findByTemplateIdIn(templateIds)
                .stream()
                .sorted(Comparator.comparingInt(EvaluationCriterion::getSortOrder)
                        .thenComparing(EvaluationCriterion::getId))
                .collect(Collectors.groupingBy(EvaluationCriterion::getTemplateId));

        return filtered.stream()
                .map(template -> templateMapper.toResponse(
                        template,
                        criteriaByTemplate.getOrDefault(template.getId(), List.of())))
                .toList();
    }
}
