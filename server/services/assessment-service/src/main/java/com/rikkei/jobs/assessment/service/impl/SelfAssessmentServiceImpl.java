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
import java.util.ArrayList;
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

        // Bảo đảm có hàng khoá (chỉ chèn ở lần gửi đầu của mỗi người dùng; các lần sau existsById trả
        // về ngay, không mở transaction riêng và không log ERROR), rồi khoá ghi để các lần gửi đồng thời
        // của cùng người dùng chạy lần lượt (kể cả lần đầu, khi chưa có bản ghi self_assessments nào).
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

        List<SelfAssessmentScore> scores = new ArrayList<>();
        for (SelfAssessmentScoreRequest s : request.scores()) {
            String note = s.note() == null || s.note().isBlank() ? null : s.note();
            scores.add(new SelfAssessmentScore(
                    new SelfAssessmentScoreId(assessment.getId(), s.skillId()), s.score().intValue(), note));
        }
        scoreRepository.saveAllAndFlush(scores);

        // Ghi sang profile-service qua HTTP trong khi vẫn giữ hàng khoá FOR UPDATE. Hai kho dữ liệu
        // không được cập nhật nguyên tử: nếu profile ghi xong nhưng commit ở assessment lỗi thì profile
        // đã có điểm mà assessment không lưu lần gửi (hiếm; coi như thiếu bền vững, không sai hành vi).
        // Thời gian giữ khoá bị chặn trên bởi connect/read-timeout của ProfileSkillClient, không vô hạn.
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
        List<SkillItem> templateSkills = skillResolver.resolve(template);
        Map<UUID, String> codeById = templateSkills.stream()
                .collect(Collectors.toMap(SkillItem::skillId, SkillItem::code, (a, b) -> a));
        Set<UUID> expected = new HashSet<>(codeById.keySet());
        Set<UUID> actual = new HashSet<>();
        Set<UUID> duplicated = new HashSet<>();
        for (SelfAssessmentScoreRequest s : scores) {
            if (!actual.add(s.skillId())) {
                duplicated.add(s.skillId());
            }
        }
        if (!duplicated.isEmpty()) {
            throw new EvaluationValidationException(
                    "Danh sách điểm không hợp lệ.",
                    Map.of("scores", "Kỹ năng bị trùng: " + labels(duplicated, codeById)));
        }
        Set<UUID> missing = new HashSet<>(expected);
        missing.removeAll(actual);
        Set<UUID> unknown = new HashSet<>(actual);
        unknown.removeAll(expected);
        if (!missing.isEmpty() || !unknown.isEmpty()) {
            String detail = (missing.isEmpty() ? "" : "Thiếu kỹ năng: " + labels(missing, codeById) + ". ")
                    + (unknown.isEmpty() ? "" : "Kỹ năng không thuộc mẫu: " + labels(unknown, codeById) + ".");
            throw new EvaluationValidationException(
                    "Danh sách điểm phải khớp đúng các kỹ năng của mẫu.", Map.of("scores", detail.trim()));
        }
    }

    /** Đổi tập id kỹ năng sang chuỗi mã để thông điệp lỗi dễ đọc; kỹ năng ngoài mẫu không có mã thì giữ id. */
    private static String labels(Set<UUID> ids, Map<UUID, String> codeById) {
        return ids.stream()
                .map(id -> codeById.getOrDefault(id, id.toString()))
                .sorted()
                .collect(Collectors.joining(", ", "[", "]"));
    }
}
