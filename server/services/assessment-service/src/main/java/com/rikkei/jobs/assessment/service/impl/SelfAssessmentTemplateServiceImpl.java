package com.rikkei.jobs.assessment.service.impl;

import com.rikkei.jobs.assessment.client.LearningClient;
import com.rikkei.jobs.assessment.client.LearningClient.LearningTarget;
import com.rikkei.jobs.assessment.dto.response.SelfAssessmentTemplateResponse;
import com.rikkei.jobs.assessment.dto.response.SelfAssessmentTemplateResponse.TargetInfo;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.assessment.service.SelfAssessmentTemplateService;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Chọn khung theo mã vị trí mục tiêu; không có thì dùng khung mặc định. */
@Service
public class SelfAssessmentTemplateServiceImpl implements SelfAssessmentTemplateService {

    /** Mẫu "Phỏng vấn kỹ thuật chung" làm khung mặc định. */
    public static final UUID DEFAULT_TEMPLATE_ID = UUID.fromString("a1000000-0000-0000-0000-000000000002");

    private final EvaluationTemplateRepository templateRepository;
    private final LearningClient learningClient;
    private final TemplateSkillResolver skillResolver;
    private final SelfAssessmentWindow window;

    public SelfAssessmentTemplateServiceImpl(
            @Lazy EvaluationTemplateRepository templateRepository,
            LearningClient learningClient,
            TemplateSkillResolver skillResolver,
            SelfAssessmentWindow window) {
        this.templateRepository = templateRepository;
        this.learningClient = learningClient;
        this.skillResolver = skillResolver;
        this.window = window;
    }

    @Override
    @Transactional(readOnly = true)
    public SelfAssessmentTemplateResponse getTemplate(AuthPrincipal principal, String bearerToken) {
        Optional<LearningTarget> target = learningClient.currentTarget(bearerToken);

        Optional<EvaluationTemplate> matched = target
                .map(LearningTarget::positionCode)
                .filter(code -> !code.isBlank())
                .flatMap(this::findByPositionCode);

        boolean isDefault = matched.isEmpty();
        EvaluationTemplate template = matched.orElseGet(this::loadDefault);

        TargetInfo targetInfo = target.map(t -> new TargetInfo(t.type(), t.name())).orElse(null);
        return new SelfAssessmentTemplateResponse(
                template.getId(),
                template.getName(),
                isDefault,
                targetInfo,
                window.nextAllowedAt(principal.getUserId()).orElse(null),
                skillResolver.resolve(template));
    }

    private Optional<EvaluationTemplate> findByPositionCode(String code) {
        return templateRepository.findByActiveTrue().stream()
                .filter(t -> t.getTargetPositionCode() != null && t.getTargetPositionCode().equalsIgnoreCase(code))
                .min(Comparator.comparing(EvaluationTemplate::getId));
    }

    private EvaluationTemplate loadDefault() {
        return templateRepository.findById(DEFAULT_TEMPLATE_ID)
                .filter(EvaluationTemplate::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khung tự đánh giá mặc định."));
    }
}
