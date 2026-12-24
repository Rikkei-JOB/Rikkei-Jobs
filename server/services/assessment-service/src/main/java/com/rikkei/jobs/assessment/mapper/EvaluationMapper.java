package com.rikkei.jobs.assessment.mapper;

import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import com.rikkei.jobs.assessment.entity.EvaluationScore;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Ánh xạ thực thể phiếu đánh giá, điểm tiêu chí và tiêu chí mẫu phiếu sang DTO phản hồi. */
@Component
public class EvaluationMapper {

    public EvaluationResponse.ScoreResponse toScoreResponse(
            EvaluationScore score, EvaluationCriterion criterion) {
        return EvaluationResponse.ScoreResponse.builder()
                .criterionId(score.getId().getCriterionId())
                .skillCode(criterion != null ? criterion.getSkillCode() : null)
                .description(criterion != null ? criterion.getDescription() : null)
                .score(score.getScore())
                .comment(score.getComment())
                .weight(criterion != null ? criterion.getWeight() : null)
                .build();
    }

    public EvaluationResponse toResponse(
            Evaluation evaluation,
            List<EvaluationScore> scores,
            Map<UUID, EvaluationCriterion> criterionById) {
        List<EvaluationResponse.ScoreResponse> scoreResponses = scores.stream()
                .sorted(Comparator.comparing(score -> score.getId().getCriterionId()))
                .map(score -> toScoreResponse(score, criterionById.get(score.getId().getCriterionId())))
                .toList();

        return EvaluationResponse.builder()
                .id(evaluation.getId())
                .templateId(evaluation.getTemplateId())
                .userId(evaluation.getUserId())
                .batchId(evaluation.getBatchId())
                .mentorId(evaluation.getMentorId())
                .context(evaluation.getContext())
                .status(evaluation.getStatus())
                .overallComment(evaluation.getOverallComment())
                .submittedAt(evaluation.getSubmittedAt())
                .scores(scoreResponses)
                .criteria(criterionById.values().stream().sorted(Comparator.comparing(EvaluationCriterion::getId))
                        .map(criterion -> new EvaluationResponse.CriterionResponse(criterion.getId(),
                                criterion.getSkillCode(), criterion.getDescription(), criterion.getWeight()))
                        .toList())
                .build();
    }
}
