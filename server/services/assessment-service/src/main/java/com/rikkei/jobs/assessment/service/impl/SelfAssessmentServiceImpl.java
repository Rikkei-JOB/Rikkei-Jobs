package com.rikkei.jobs.assessment.service.impl;

import com.rikkei.jobs.assessment.client.ProfileSkillClient;
import com.rikkei.jobs.assessment.client.ProfileSkillClient.SelfScoreItem;
import com.rikkei.jobs.assessment.config.EvaluationValidationException;
import com.rikkei.jobs.assessment.config.SelfAssessmentTooSoonException;
import com.rikkei.jobs.assessment.dto.request.SelfAssessmentScoreRequest;
import com.rikkei.jobs.assessment.dto.request.SubmitSelfAssessmentRequest;
import com.rikkei.jobs.assessment.dto.response.SelfAssessmentCreatedResponse;
import com.rikkei.jobs.assessment.dto.response.SelfAssessmentTemplateResponse.SkillItem;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.entity.SelfAssessment;
import com.rikkei.jobs.assessment.entity.SelfAssessmentScore;
import com.rikkei.jobs.assessment.entity.SelfAssessmentScoreId;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentLockRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentScoreRepository;
import com.rikkei.jobs.assessment.service.SelfAssessmentService;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gửi tự đánh giá: khoá theo người dùng, kiểm cửa sổ 7 ngày, kiểm tập kỹ năng, lưu rồi ghi điểm sang
 * profile-service. Mọi lỗi sau khi lưu đều rollback toàn bộ.
 */
@Service
public class SelfAssessmentServiceImpl implements SelfAssessmentService {

    private final SelfAssessmentLockService lockService;
    private final SelfAssessmentLockRepository lockRepository;
    private final SelfAssessmentRepository assessmentRepository;
    private final SelfAssessmentScoreRepository scoreRepository;
    private final EvaluationTemplateRepository templateRepository;
    private final SelfAssessmentWindow window;
    private final TemplateSkillResolver skillResolver;
    private final ProfileSkillClient profileSkillClient;
    private final Clock clock;

    public SelfAssessmentServiceImpl(
            SelfAssessmentLockService lockService,
            @Lazy SelfAssessmentLockRepository lockRepository,
            @Lazy SelfAssessmentRepository assessmentRepository,
            @Lazy SelfAssessmentScoreRepository scoreRepository,
            @Lazy EvaluationTemplateRepository templateRepository,
            SelfAssessmentWindow window,
            TemplateSkillResolver skillResolver,
            ProfileSkillClient profileSkillClient,
            Clock clock) {
        this.lockService = lockService;
        this.lockRepository = lockRepository;
        this.assessmentRepository = assessmentRepository;
        this.scoreRepository = scoreRepository;
        this.templateRepository = templateRepository;
        this.window = window;
        this.skillResolver = skillResolver;
        this.profileSkillClient = profileSkillClient;
        this.clock = clock;
    }

    @Override
    @Transactional
    public SelfAssessmentCreatedResponse submit(
            AuthPrincipal principal, String bearerToken, SubmitSelfAssessmentRequest request) {
        UUID userId = principal.getUserId();

        // Hàng khoá được tạo ở transaction riêng, rồi khoá ghi ở transaction chính để các lần gửi
        // đồng thời của cùng người dùng chạy lần lượt (kể cả lần gửi đầu tiên, khi chưa có bản ghi nào).
        lockService.ensureLockRow(userId);
        lockRepository.findForUpdateByUserId(userId);

        window.nextAllowedAt(userId).ifPresent(next -> {
            throw new SelfAssessmentTooSoonException(next);
        });

        EvaluationTemplate template = templateRepository.findById(request.templateId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy mẫu đánh giá."));
        if (!template.isActive()) {
            throw new BadRequestException("Mẫu đánh giá đã ngừng sử dụng.");
        }

        validateSkillSet(template, request.scores());

        Instant submittedAt = clock.instant();
        SelfAssessment assessment = new SelfAssessment();
        assessment.setUserId(userId);
        assessment.setTemplateId(template.getId());
        assessment.setSubmittedAt(submittedAt);
        assessment = assessmentRepository.saveAndFlush(assessment);

        List<SelfAssessmentScore> scores = new java.util.ArrayList<>();
        for (SelfAssessmentScoreRequest s : request.scores()) {
            String note = s.note() == null || s.note().isBlank() ? null : s.note();
            scores.add(new SelfAssessmentScore(
                    new SelfAssessmentScoreId(assessment.getId(), s.skillId()), s.score().intValue(), note));
        }
        scoreRepository.saveAllAndFlush(scores);

        profileSkillClient.mergeSelfScores(
                userId,
                request.scores().stream()
                        .map(s -> new SelfScoreItem(s.skillId(), s.score().intValue()))
                        .toList(),
                bearerToken);

        return new SelfAssessmentCreatedResponse(
                assessment.getId(),
                template.getId(),
                submittedAt,
                submittedAt.plus(SelfAssessmentWindow.WINDOW));
    }

    /** Điểm gửi lên phải đúng bằng tập kỹ năng của mẫu: đủ, không thừa, không trùng. */
    private void validateSkillSet(EvaluationTemplate template, List<SelfAssessmentScoreRequest> scores) {
        Set<UUID> expected = skillResolver.resolve(template).stream()
                .map(SkillItem::skillId)
                .collect(Collectors.toSet());
        Set<UUID> actual = new HashSet<>();
        Set<UUID> duplicated = new HashSet<>();
        for (SelfAssessmentScoreRequest s : scores) {
            if (!actual.add(s.skillId())) {
                duplicated.add(s.skillId());
            }
        }
        if (!duplicated.isEmpty()) {
            throw new EvaluationValidationException(
                    "Danh sách điểm không hợp lệ.", Map.of("scores", "Kỹ năng bị trùng: " + duplicated));
        }
        Set<UUID> missing = new HashSet<>(expected);
        missing.removeAll(actual);
        Set<UUID> unknown = new HashSet<>(actual);
        unknown.removeAll(expected);
        if (!missing.isEmpty() || !unknown.isEmpty()) {
            String detail = (missing.isEmpty() ? "" : "Thiếu kỹ năng: " + missing + ". ")
                    + (unknown.isEmpty() ? "" : "Kỹ năng không thuộc mẫu: " + unknown + ".");
            throw new EvaluationValidationException(
                    "Danh sách điểm phải khớp đúng các kỹ năng của mẫu.", Map.of("scores", detail.trim()));
        }
    }
}
