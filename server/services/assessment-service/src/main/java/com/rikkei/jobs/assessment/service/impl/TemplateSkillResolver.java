package com.rikkei.jobs.assessment.service.impl;

import com.rikkei.jobs.assessment.client.ProfileSkillClient;
import com.rikkei.jobs.assessment.client.ProfileSkillClient.SkillRef;
import com.rikkei.jobs.assessment.dto.response.SelfAssessmentTemplateResponse.SkillItem;
import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.repository.EvaluationCriterionRepository;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/** Đổi tiêu chí của một khung đánh giá thành danh sách kỹ năng khả dụng theo danh mục profile-service. */
@Component
public class TemplateSkillResolver {

    private final EvaluationCriterionRepository criterionRepository;
    private final ProfileSkillClient profileSkillClient;

    public TemplateSkillResolver(
            @Lazy EvaluationCriterionRepository criterionRepository, ProfileSkillClient profileSkillClient) {
        this.criterionRepository = criterionRepository;
        this.profileSkillClient = profileSkillClient;
    }

    /**
     * Gộp tiêu chí trùng kỹ năng (theo thứ tự sortOrder rồi id), bỏ kỹ năng không có hoặc đã ngừng kích hoạt.
     *
     * @throws ResourceNotFoundException khi không còn kỹ năng khả dụng nào
     * @throws com.rikkei.jobs.assessment.config.ExternalUnavailableException khi không đọc được danh mục
     */
    public List<SkillItem> resolve(EvaluationTemplate template) {
        List<EvaluationCriterion> criteria = criterionRepository.findByTemplateId(template.getId()).stream()
                .sorted(Comparator.comparingInt(EvaluationCriterion::getSortOrder)
                        .thenComparing(EvaluationCriterion::getId))
                .toList();

        Map<String, SkillRef> catalogue = profileSkillClient.listSkills().stream()
                .filter(SkillRef::active)
                .collect(Collectors.toMap(SkillRef::code, s -> s, (a, b) -> a));

        Map<String, List<String>> descriptionsByCode = new LinkedHashMap<>();
        for (EvaluationCriterion criterion : criteria) {
            if (catalogue.containsKey(criterion.getSkillCode())) {
                descriptionsByCode
                        .computeIfAbsent(criterion.getSkillCode(), k -> new java.util.ArrayList<>())
                        .add(criterion.getDescription());
            }
        }

        List<SkillItem> skills = descriptionsByCode.entrySet().stream()
                .map(e -> {
                    SkillRef ref = catalogue.get(e.getKey());
                    return new SkillItem(ref.id(), ref.code(), ref.name(), String.join("; ", e.getValue()));
                })
                .toList();
        if (skills.isEmpty()) {
            throw new ResourceNotFoundException("Khung đánh giá không còn kỹ năng khả dụng.");
        }
        return skills;
    }
}
