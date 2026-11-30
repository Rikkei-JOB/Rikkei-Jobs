package com.rikkei.jobs.assessment.service.impl;

import com.rikkei.jobs.assessment.dto.request.CreateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.request.ScoreInput;
import com.rikkei.jobs.assessment.dto.request.UpdateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import com.rikkei.jobs.assessment.entity.EvaluationScore;
import com.rikkei.jobs.assessment.entity.EvaluationScoreId;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.mapper.EvaluationMapper;
import com.rikkei.jobs.assessment.repository.EvaluationCriterionRepository;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationScoreRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.assessment.service.EvaluationService;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.access.OwnershipGuard;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Triển khai nghiệp vụ tạo nháp, cập nhật nháp và xem chi tiết phiếu đánh giá của mentor. */
@Service
public class EvaluationServiceImpl implements EvaluationService {

    private static final String TEMPLATE_NOT_FOUND = "Không tìm thấy mẫu phiếu";
    private static final String EVALUATION_NOT_FOUND = "Không tìm thấy phiếu đánh giá";
    private static final String EVALUATION_ALREADY_SUBMITTED = "Phiếu đã gửi, không thể sửa";

    private final EvaluationRepository evaluationRepository;
    private final EvaluationScoreRepository scoreRepository;
    private final EvaluationTemplateRepository templateRepository;
    private final EvaluationCriterionRepository criterionRepository;
    private final EvaluationMapper evaluationMapper;

    public EvaluationServiceImpl(
            @Lazy EvaluationRepository evaluationRepository,
            @Lazy EvaluationScoreRepository scoreRepository,
            @Lazy EvaluationTemplateRepository templateRepository,
            @Lazy EvaluationCriterionRepository criterionRepository,
            EvaluationMapper evaluationMapper) {
        this.evaluationRepository = evaluationRepository;
        this.scoreRepository = scoreRepository;
        this.templateRepository = templateRepository;
        this.criterionRepository = criterionRepository;
        this.evaluationMapper = evaluationMapper;
    }

    @Override
    @Transactional
    public EvaluationResponse create(CreateEvaluationRequest request, AuthPrincipal principal) {
        EvaluationTemplate template = templateRepository
                .findById(request.getTemplateId())
                .orElseThrow(() -> new ResourceNotFoundException(TEMPLATE_NOT_FOUND));

        if (request.getContext() != template.getContext()) {
            throw new BadRequestException("Bối cảnh đánh giá không khớp với mẫu phiếu");
        }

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
        evaluation.setInterviewRoundId(request.getInterviewRoundId());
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

    @Override
    @Transactional
    public EvaluationResponse update(
            UUID id, UpdateEvaluationRequest request, AuthPrincipal principal) {
        Evaluation evaluation = evaluationRepository
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(EVALUATION_NOT_FOUND));

        if (principal == null
                || principal.getUserId() == null
                || !Objects.equals(evaluation.getMentorId(), principal.getUserId())) {
            throw new ResourceNotFoundException(EVALUATION_NOT_FOUND);
        }

        if (evaluation.getStatus() != EvaluationStatus.DRAFT) {
            throw new ConflictException(EVALUATION_ALREADY_SUBMITTED);
        }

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
    @Transactional(readOnly = true)
    public EvaluationResponse get(UUID id, AuthPrincipal principal) {
        Evaluation evaluation = evaluationRepository
                .findById(id)
                .orElseThrow(() -> OwnershipGuard.notFound(EVALUATION_NOT_FOUND));

        OwnershipGuard.requireOwner(principal, evaluation.getMentorId(), EVALUATION_NOT_FOUND);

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
}
