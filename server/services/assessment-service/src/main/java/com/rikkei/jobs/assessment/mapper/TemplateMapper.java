package com.rikkei.jobs.assessment.mapper;

import com.rikkei.jobs.assessment.dto.response.CriterionResponse;
import com.rikkei.jobs.assessment.dto.response.TemplateResponse;
import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import java.util.List;
import org.springframework.stereotype.Component;

/** Ánh xạ thực thể mẫu phiếu đánh giá và tiêu chí sang DTO phản hồi. */
@Component
public class TemplateMapper {

    public CriterionResponse toCriterionResponse(EvaluationCriterion criterion) {
        return CriterionResponse.builder()
                .id(criterion.getId())
                .skillCode(criterion.getSkillCode())
                .description(criterion.getDescription())
                .weight(criterion.getWeight())
                .build();
    }

    public TemplateResponse toResponse(EvaluationTemplate template, List<EvaluationCriterion> criteria) {
        List<CriterionResponse> criterionResponses = criteria.stream()
                .map(this::toCriterionResponse)
                .toList();
        return TemplateResponse.builder()
                .id(template.getId())
                .name(template.getName())
                .position(template.getPosition())
                .targetPositionCode(template.getTargetPositionCode())
                .context(template.getContext())
                .active(template.isActive())
                .criteria(criterionResponses)
                .build();
    }
}
