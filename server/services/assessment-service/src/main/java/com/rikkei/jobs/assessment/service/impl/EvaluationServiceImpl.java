package com.rikkei.jobs.assessment.service.impl;

import com.rikkei.jobs.assessment.client.MentorSkillRecord;
import com.rikkei.jobs.assessment.client.ProfileEvidenceClient;
import com.rikkei.jobs.assessment.client.PublicProfileClient;
import com.rikkei.jobs.assessment.config.EvaluationLinkRequestFilter;
import com.rikkei.jobs.assessment.config.EvaluationValidationException;
import com.rikkei.jobs.assessment.dto.request.CreateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.request.ScoreInput;
import com.rikkei.jobs.assessment.dto.request.UpdateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.assessment.dto.response.ProfileEvaluationResponse;
import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import com.rikkei.jobs.assessment.entity.EvaluationScore;
import com.rikkei.jobs.assessment.entity.EvaluationScoreId;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.mapper.EvaluationMapper;
import com.rikkei.jobs.assessment.repository.EvaluationBatchRepository;
import com.rikkei.jobs.assessment.repository.EvaluationCancellationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationCriterionRepository;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationScoreRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.assessment.service.EvaluationService;
import com.rikkei.jobs.assessment.service.InternshipEvaluationAccess;
import com.rikkei.jobs.assessment.config.EvaluationLinkException;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.common.config.exception.ForbiddenException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.access.OwnershipGuard;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Triển khai nghiệp vụ tạo nháp, cập nhật nháp, xem chi tiết và gửi phiếu đánh giá của mentor. */
@Slf4j
@Service
public class EvaluationServiceImpl implements EvaluationService {

    private static final String EVALUATION_NOT_FOUND = "Không tìm thấy phiếu đánh giá";
    private static final String EVALUATION_ALREADY_SUBMITTED = "Phiếu đã gửi, không thể sửa";

    private final EvaluationRepository evaluationRepository;
    private final InternshipEvaluationAccess internshipAccess;
    private final EvaluationBatchRepository batchRepository;
    private final EvaluationCancellationRepository cancellationRepository;
    private final EvaluationScoreRepository scoreRepository;
    private final EvaluationTemplateRepository templateRepository;
    private final EvaluationCriterionRepository criterionRepository;
    private final EvaluationMapper evaluationMapper;
    private final ProfileEvidenceClient profileEvidenceClient;
    private final PublicProfileClient publicProfileClient;

    public EvaluationServiceImpl(
            @Lazy EvaluationRepository evaluationRepository,
            InternshipEvaluationAccess internshipAccess,
            EvaluationBatchRepository batchRepository,
            EvaluationCancellationRepository cancellationRepository,
            @Lazy EvaluationScoreRepository scoreRepository,
            @Lazy EvaluationTemplateRepository templateRepository,
            @Lazy EvaluationCriterionRepository criterionRepository,
            EvaluationMapper evaluationMapper,
            ProfileEvidenceClient profileEvidenceClient,
            PublicProfileClient publicProfileClient) {
        this.evaluationRepository = evaluationRepository;
        this.internshipAccess = internshipAccess;
        this.batchRepository = batchRepository;
        this.cancellationRepository = cancellationRepository;
        this.scoreRepository = scoreRepository;
        this.templateRepository = templateRepository;
        this.criterionRepository = criterionRepository;
        this.evaluationMapper = evaluationMapper;
        this.profileEvidenceClient = profileEvidenceClient;
        this.publicProfileClient = publicProfileClient;
    }

    @Override
    @Transactional
    public EvaluationResponse submit(UUID id, AuthPrincipal principal, String authorizationHeader) {
        Evaluation evaluation = evaluationRepository
                .findForUpdateById(id)
                .orElseThrow(() -> new ResourceNotFoundException(EVALUATION_NOT_FOUND));

        if (principal == null
                || principal.getUserId() == null
                || !Objects.equals(evaluation.getMentorId(), principal.getUserId())) {
            throw new ResourceNotFoundException(EVALUATION_NOT_FOUND);
        }

        requireMentorEvaluationAccess(evaluation, principal);
        requireDraft(evaluation);

        if (evaluation.getContext() == EvaluationContext.INTERNSHIP) {
            internshipAccess.authorizeSubmission(evaluation.getUserId(), evaluation.getBatchId(), principal.getUserId(),
                    evaluation.getTemplateId(), !(principal instanceof EvaluationLinkRequestFilter.Principal));
        }

        List<EvaluationCriterion> criteria = criterionRepository.findByTemplateId(evaluation.getTemplateId());
        Map<UUID, EvaluationCriterion> criterionById =
                criteria.stream().collect(Collectors.toMap(EvaluationCriterion::getId, Function.identity()));
        List<EvaluationScore> scores = scoreRepository.findByIdEvaluationId(evaluation.getId());
        Map<UUID, EvaluationScore> scoreByCriterion =
                scores.stream().collect(Collectors.toMap(s -> s.getId().getCriterionId(), Function.identity()));

        Map<String, String> missing = new LinkedHashMap<>();
        for (EvaluationCriterion criterion : criteria) {
            EvaluationScore score = scoreByCriterion.get(criterion.getId());
            if (score == null || score.getScore() == null) {
                missing.put("scores." + criterion.getId(), "Thiếu điểm cho tiêu chí " + criterion.getSkillCode());
            }
        }
        if (!missing.isEmpty()) {
            throw new EvaluationValidationException("Cần chấm đủ điểm mọi tiêu chí trước khi gửi phiếu", missing);
        }

        Instant now = Instant.now();
        evaluation.setStatus(EvaluationStatus.SUBMITTED);
        evaluation.setSubmittedAt(now);
        evaluation.setUpdatedAt(now);
        Evaluation saved = evaluationRepository.saveAndFlush(evaluation);

        String title = templateRepository
                .findById(saved.getTemplateId())
                .map(t -> t.getName() + " (" + saved.getContext() + ")")
                .orElse("Phiếu đánh giá (" + saved.getContext() + ")");
        String evaluationRef = "eval:" + saved.getId();
        List<MentorSkillRecord> records = criteria.stream()
                .map(c -> new MentorSkillRecord(
                        c.getSkillCode(),
                        BigDecimal.valueOf(scoreByCriterion.get(c.getId()).getScore()),
                        c.getWeight(),
                        title,
                        saved.getSubmittedAt(),
                        evaluationRef + ":crit:" + c.getId()))
                .toList();

        // Đăng ký bù trừ TRƯỚC khi push: nếu giao dịch vẫn rollback sau khi push thành công
        // (lỗi lúc commit...) thì xoá nhóm bằng chứng đã ghi, không còn khoảng hở giữa push và đăng ký.
        // Cờ pushed đảm bảo chỉ bù trừ khi push đã thực sự chạy (tránh gọi xoá thừa khi push ném lỗi).
        UUID candidateId = saved.getUserId();
        boolean[] pushed = {false};
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK || !pushed[0]) {
                    return;
                }
                try {
                    pushEvidence(candidateId, evaluationRef, List.of(), principal, authorizationHeader);
                } catch (Exception e) {
                    log.error("Bù trừ thất bại, bằng chứng {} còn sót ở profile-service: {}",
                            evaluationRef, e.getMessage());
                }
            }
        });

        // Gọi trước commit: lỗi ném ra thì rollback, phiếu vẫn DRAFT.
        pushEvidence(candidateId, evaluationRef, records, principal, authorizationHeader);
        pushed[0] = true;

        return evaluationMapper.toResponse(saved, scores, criterionById);
    }

    private void pushEvidence(UUID userId, String ref, List<MentorSkillRecord> records,
            AuthPrincipal principal, String authorizationHeader) {
        if (principal instanceof EvaluationLinkRequestFilter.Principal) {
            profileEvidenceClient.pushScopedMentorEvidence(userId, ref, records);
        } else {
            profileEvidenceClient.pushMentorEvidence(userId, ref, records, authorizationHeader);
        }
    }

    @Override
    @Transactional
    public EvaluationResponse create(CreateEvaluationRequest request, AuthPrincipal principal) {
        return create(request, principal, false);
    }

    @Override
    @Transactional
    public EvaluationResponse createForTask(CreateEvaluationRequest request, AuthPrincipal principal) {
        return create(request, principal, true);
    }

    private EvaluationResponse create(CreateEvaluationRequest request, AuthPrincipal principal, boolean allowUnconfiguredBatch) {
        if (request.getContext() == EvaluationContext.INTERVIEW || request.getInterviewRoundId() != null) {
            throw new ForbiddenException("Mentor không có quyền truy cập đánh giá phỏng vấn.");
        }
        if (Objects.equals(principal.getUserId(), request.getUserId())) {
            throw new BadRequestException("Không thể tự đánh giá chính mình");
        }

        internshipAccess.authorizeCreation(request.getUserId(), request.getBatchId(), principal.getUserId(),
                request.getTemplateId(), allowUnconfiguredBatch);
        // Dòng đợt đang bị khóa nên không có lượt hủy nào chen giữa lần kiểm tra này và lúc tạo phiếu.
        if (cancellationRepository.exists(request.getUserId(), request.getBatchId(), principal.getUserId())) {
            throw cancelled();
        }
        var existing = evaluationRepository.findByUserIdAndInternshipBatchKeyAndMentorId(
                request.getUserId(), request.getBatchId(), principal.getUserId());
        if (existing.isPresent()) {
            Evaluation saved = existing.get();
            if (saved.getStatus() == EvaluationStatus.SUBMITTED) {
                return get(saved.getId(), principal);
            }
            if (!Objects.equals(saved.getTemplateId(), request.getTemplateId())) {
                throw new EvaluationLinkException(HttpStatus.CONFLICT, "EVALUATION_TEMPLATE_MISMATCH",
                        "Phiếu nháp hiện có dùng mẫu khác với cấu hình của đợt thực tập");
            }
            requireInternshipTemplate(request.getTemplateId());
            return get(saved.getId(), principal);
        }
        EvaluationTemplate template = requireInternshipTemplate(request.getTemplateId());

        Map<UUID, EvaluationCriterion> criterionById = criterionRepository
                .findByTemplateId(template.getId())
                .stream()
                .collect(Collectors.toMap(EvaluationCriterion::getId, Function.identity()));

        List<ScoreInput> scoreInputs = request.getScores() == null ? List.of() : request.getScores();
        validateScoreCriteria(scoreInputs, criterionById);

        Instant now = Instant.now();
        Evaluation evaluation = new Evaluation();
        evaluation.setTemplateId(template.getId());
        evaluation.setUserId(request.getUserId());
        evaluation.setMentorId(principal.getUserId());
        evaluation.setContext(request.getContext());
        evaluation.setBatchId(request.getBatchId());
        evaluation.setStatus(EvaluationStatus.DRAFT);
        evaluation.setOverallComment(request.getOverallComment());
        evaluation.setCreatedAt(now);
        evaluation.setUpdatedAt(now);

        Evaluation saved = evaluationRepository.saveAndFlush(evaluation);

        List<EvaluationScore> savedScores = scoreInputs.isEmpty()
                ? List.of()
                : scoreRepository.saveAllAndFlush(scoreInputs.stream()
                        .map(input -> new EvaluationScore(
                                new EvaluationScoreId(saved.getId(), input.getCriterionId()),
                                input.getScore(),
                                input.getComment()))
                        .toList());

        return evaluationMapper.toResponse(saved, savedScores, criterionById);
    }

    private EvaluationTemplate requireInternshipTemplate(UUID templateId) {
        if (templateId != null) {
            var template = templateRepository.findById(templateId)
                    .filter(candidate -> candidate.isActive() && candidate.getContext() == EvaluationContext.INTERNSHIP);
            if (template.isPresent()) return template.get();
        }
        throw new EvaluationLinkException(HttpStatus.CONFLICT, "EVALUATION_TEMPLATE_UNCONFIGURED",
                "Đợt thực tập chưa có mẫu phiếu đánh giá đang hoạt động");
    }

    @Override
    @Transactional
    public EvaluationResponse update(
            UUID id, UpdateEvaluationRequest request, AuthPrincipal principal) {
        Evaluation evaluation = evaluationRepository
                .findForUpdateById(id)
                .orElseThrow(() -> new ResourceNotFoundException(EVALUATION_NOT_FOUND));

        if (principal == null
                || principal.getUserId() == null
                || !Objects.equals(evaluation.getMentorId(), principal.getUserId())) {
            throw new ResourceNotFoundException(EVALUATION_NOT_FOUND);
        }

        requireMentorEvaluationAccess(evaluation, principal);
        requireDraft(evaluation);

        Map<UUID, EvaluationCriterion> criterionById = criterionRepository
                .findByTemplateId(evaluation.getTemplateId())
                .stream()
                .collect(Collectors.toMap(EvaluationCriterion::getId, Function.identity()));

        List<ScoreInput> scoreInputs = request.getScores() == null ? List.of() : request.getScores();
        validateScoreCriteria(scoreInputs, criterionById);

        scoreRepository.deleteByIdEvaluationId(evaluation.getId());
        scoreRepository.flush();

        List<EvaluationScore> savedScores = scoreInputs.isEmpty()
                ? List.of()
                : scoreRepository.saveAllAndFlush(scoreInputs.stream()
                        .map(input -> new EvaluationScore(
                                new EvaluationScoreId(evaluation.getId(), input.getCriterionId()),
                                input.getScore(),
                                input.getComment()))
                        .toList());

        evaluation.setOverallComment(request.getOverallComment());
        evaluation.setUpdatedAt(Instant.now());
        Evaluation saved = evaluationRepository.saveAndFlush(evaluation);

        return evaluationMapper.toResponse(saved, savedScores, criterionById);
    }

    @Override
    @Transactional
    public void discardDraft(UUID id, AuthPrincipal principal) {
        UUID batchId = evaluationRepository.findBatchId(id, principal.getUserId(), EvaluationContext.INTERNSHIP)
                .orElseThrow(() -> new ResourceNotFoundException(EVALUATION_NOT_FOUND));
        // Khóa đợt trước, phiếu sau: cùng thứ tự với tạo phiếu và hủy đánh giá.
        batchRepository.lockForId(batchId);
        Evaluation evaluation = evaluationRepository.findForUpdateById(id)
                .orElseThrow(() -> new ResourceNotFoundException(EVALUATION_NOT_FOUND));
        requireDraft(evaluation);
        internshipAccess.requireCurrentAssignment(evaluation.getUserId(), batchId, principal.getUserId());
        cancellationRepository.detachEvaluation(id);
        // evaluation_scores xóa theo nhờ ON DELETE CASCADE.
        evaluationRepository.delete(evaluation);
    }

    @Override
    @Transactional
    public void cancelTask(UUID userId, UUID batchId, String reason, AuthPrincipal principal) {
        UUID mentorId = principal.getUserId();
        internshipAccess.requireCurrentAssignment(userId, batchId, mentorId);
        batchRepository.lockForId(batchId);
        if (cancellationRepository.exists(userId, batchId, mentorId)) {
            throw cancelled();
        }
        Evaluation evaluation = evaluationRepository.findForUpdateByTask(userId, batchId, mentorId).orElse(null);
        if (evaluation != null) {
            requireDraft(evaluation);
            evaluation.setStatus(EvaluationStatus.CANCELLED);
            evaluationRepository.saveAndFlush(evaluation);
        }
        cancellationRepository.insert(userId, batchId, mentorId, evaluation == null ? null : evaluation.getId(),
                reason, Instant.now());
    }

    private static void requireDraft(Evaluation evaluation) {
        if (evaluation.getStatus() == EvaluationStatus.CANCELLED) {
            throw cancelled();
        }
        if (evaluation.getStatus() != EvaluationStatus.DRAFT) {
            throw new ConflictException(EVALUATION_ALREADY_SUBMITTED);
        }
    }

    private static EvaluationLinkException cancelled() {
        return new EvaluationLinkException(HttpStatus.CONFLICT, "EVALUATION_CANCELLED",
                "Phiếu đánh giá đã hủy, chỉ xem được");
    }

    private static void requireMentorEvaluationAccess(Evaluation evaluation, AuthPrincipal principal) {
        if (principal.getRole() == Role.MENTOR
                && (evaluation.getContext() == EvaluationContext.INTERVIEW || evaluation.getInterviewRoundId() != null)) {
            throw new ResourceNotFoundException(EVALUATION_NOT_FOUND);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public EvaluationResponse get(UUID id, AuthPrincipal principal) {
        Evaluation evaluation = evaluationRepository
                .findById(id)
                .orElseThrow(() -> OwnershipGuard.notFound(EVALUATION_NOT_FOUND));

        OwnershipGuard.requireOwner(principal, evaluation.getMentorId(), EVALUATION_NOT_FOUND);
        requireMentorEvaluationAccess(evaluation, principal);

        List<EvaluationScore> scores = scoreRepository.findByIdEvaluationId(evaluation.getId());
        Map<UUID, EvaluationCriterion> criterionById = criterionRepository
                .findByTemplateId(evaluation.getTemplateId())
                .stream()
                .collect(Collectors.toMap(EvaluationCriterion::getId, Function.identity()));

        return evaluationMapper.toResponse(evaluation, scores, criterionById);
    }

    private void validateScoreCriteria(
            List<ScoreInput> scoreInputs, Map<UUID, EvaluationCriterion> criterionById) {
        Set<UUID> seenCriterionIds = new HashSet<>();
        for (ScoreInput input : scoreInputs) {
            if (!criterionById.containsKey(input.getCriterionId())) {
                throw new BadRequestException("Tiêu chí đánh giá không thuộc mẫu phiếu đã chọn");
            }
            if (!seenCriterionIds.add(input.getCriterionId())) {
                throw new BadRequestException("Danh sách điểm chứa tiêu chí bị trùng lặp");
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfileEvaluationResponse> listProfileEvaluations(
            UUID userId, AuthPrincipal principal, String authorizationHeader) {
        if (!canViewProfileEvaluations(userId, principal, authorizationHeader)) {
            throw new ResourceNotFoundException(EVALUATION_NOT_FOUND);
        }
        List<Evaluation> evaluations = evaluationRepository
                .findByUserIdAndStatusOrderBySubmittedAtDesc(userId, EvaluationStatus.SUBMITTED);
        if (evaluations.isEmpty()) {
            return List.of();
        }
        Set<UUID> templateIds = evaluations.stream().map(Evaluation::getTemplateId).collect(Collectors.toSet());
        Map<UUID, String> templateNames = templateRepository.findAllById(templateIds).stream()
                .collect(Collectors.toMap(EvaluationTemplate::getId, EvaluationTemplate::getName));
        Map<UUID, EvaluationCriterion> criteria = criterionRepository.findByTemplateIdIn(templateIds).stream()
                .collect(Collectors.toMap(EvaluationCriterion::getId, Function.identity()));
        Map<UUID, List<EvaluationScore>> scoresByEvaluation = scoreRepository
                .findByIdEvaluationIdIn(evaluations.stream().map(Evaluation::getId).toList()).stream()
                .collect(Collectors.groupingBy(s -> s.getId().getEvaluationId()));

        return evaluations.stream()
                .map(e -> ProfileEvaluationResponse.builder()
                        .evaluationId(e.getId())
                        .mentorId(e.getMentorId())
                        .context(e.getContext())
                        .submittedAt(e.getSubmittedAt())
                        .templateName(templateNames.get(e.getTemplateId()))
                        .overallComment(e.getOverallComment())
                        .scores(scoresByEvaluation.getOrDefault(e.getId(), List.of()).stream()
                                .filter(s -> criteria.containsKey(s.getId().getCriterionId()))
                                .map(s -> {
                                    EvaluationCriterion c = criteria.get(s.getId().getCriterionId());
                                    return ProfileEvaluationResponse.ScoreItem.builder()
                                            .skillCode(c.getSkillCode())
                                            .description(c.getDescription())
                                            .score(s.getScore())
                                            .weight(c.getWeight())
                                            .comment(s.getComment())
                                            .build();
                                })
                                .toList())
                        .build())
                .toList();
    }

    private boolean canViewProfileEvaluations(UUID userId, AuthPrincipal principal, String authorizationHeader) {
        if (principal == null || principal.getUserId() == null || principal.getRole() == null) {
            return false;
        }
        if (Objects.equals(principal.getUserId(), userId)) {
            return true;
        }
        Role role = principal.getRole();
        if (role == Role.STAFF || role == Role.ADMIN) {
            return true;
        }
        return role == Role.HR && publicProfileClient.isPublic(userId, authorizationHeader);
    }
}
