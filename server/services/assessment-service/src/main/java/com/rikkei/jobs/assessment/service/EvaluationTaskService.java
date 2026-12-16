package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.client.EvaluationTaskClient;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.assessment.dto.request.CreateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.request.OpenEvaluationTaskRequest;
import com.rikkei.jobs.assessment.dto.response.EvaluationCandidateResponse;
import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.assessment.dto.response.EvaluationTaskListResponse;
import com.rikkei.jobs.assessment.dto.response.EvaluationTaskListResponse.Item;
import com.rikkei.jobs.assessment.dto.response.EvaluationTaskListResponse.Status;
import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.repository.EvaluationBatchRepository;
import com.rikkei.jobs.assessment.repository.EvaluationBatchRepository.Batch;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Việc cần đánh giá của mentor (DG-04). Danh sách luôn dựng từ phân công thật (đợt thực tập và vòng phỏng vấn
 * gắn email mentor), nên việc của mentor khác không bao giờ xuất hiện hoặc mở được từ đây.
 */
@Service
public class EvaluationTaskService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    /** Số ngày mentor được chấm sau khi đợt thực tập kết thúc / sau ngày phỏng vấn. */
    private static final int INTERNSHIP_DUE_DAYS = 7;
    private static final int INTERVIEW_DUE_DAYS = 3;

    private final EvaluationTaskClient client;
    private final EvaluationService evaluationService;
    private final EvaluationRepository evaluations;
    private final EvaluationBatchRepository batches;
    private final EvaluationTemplateRepository templates;

    /** @Lazy như các service khác: test không có DB (AssessmentPingControllerTest) vẫn dựng được context. */
    public EvaluationTaskService(EvaluationTaskClient client, EvaluationService evaluationService,
                                 @Lazy EvaluationRepository evaluations, EvaluationBatchRepository batches,
                                 @Lazy EvaluationTemplateRepository templates) {
        this.client = client;
        this.evaluationService = evaluationService;
        this.evaluations = evaluations;
        this.batches = batches;
        this.templates = templates;
    }

    public EvaluationTaskListResponse list(
            EvaluationContext context, String batchId, AuthPrincipal mentor, String authorization) {
        List<Item> items = (context == EvaluationContext.INTERNSHIP
                ? internshipTasks(batchId, mentor.getUserId(), authorization)
                : interviewTasks(mentor.getUserId(), authorization))
                .stream()
                .sorted(Comparator.comparing((Item item) -> item.status() == Status.SUBMITTED)
                        .thenComparing(Item::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Item::candidateName))
                .toList();
        return new EvaluationTaskListResponse(
                items, items.stream().filter(item -> item.status() != Status.SUBMITTED).count());
    }

    /** Mở phiếu của một việc: trả phiếu đã có, hoặc tạo phiếu nháp theo mẫu của đợt / mẫu mentor chọn. */
    public EvaluationResponse open(OpenEvaluationTaskRequest request, AuthPrincipal mentor, String authorization) {
        Item task = list(request.context(), null, mentor, authorization).items().stream()
                .filter(item -> request.context() == EvaluationContext.INTERNSHIP
                        ? item.userId().equals(request.userId()) && item.batchId().equals(request.batchId())
                        : item.interviewRoundId().equals(request.interviewRoundId()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy người cần đánh giá"));
        if (task.evaluationId() != null) {
            return evaluationService.get(task.evaluationId(), mentor);
        }
        UUID templateId = task.templateId() != null ? task.templateId() : request.templateId();
        if (templateId == null) {
            throw new BadRequestException("Chọn mẫu phiếu trước khi bắt đầu đánh giá");
        }
        UUID evaluationBatchId = task.batchId() == null ? null : batches.ensure(task.batchId()).id();
        var draft = new CreateEvaluationRequest(templateId, task.userId(), task.context(),
                evaluationBatchId, task.interviewRoundId(), null, null);
        try {
            return evaluationService.createForTask(draft, mentor);
        } catch (DataIntegrityViolationException ex) {
            // Hai tab cùng mở một vòng: tab kia vừa tạo xong, lần gọi này trả lại phiếu đó.
            return evaluationService.createForTask(draft, mentor);
        }
    }

    public EvaluationCandidateResponse candidate(UUID evaluationId, AuthPrincipal mentor, String authorization) {
        EvaluationResponse evaluation = evaluationService.get(evaluationId, mentor);
        String batchId = evaluation.getBatchId() == null ? null : batches.findAll().stream()
                .filter(batch -> batch.id().equals(evaluation.getBatchId())).map(Batch::pmCode).findFirst().orElse(null);
        var summary = client.candidate(evaluation.getUserId(), batchId, authorization);
        var user = client.users(Set.of(evaluation.getUserId())).get(evaluation.getUserId());
        return new EvaluationCandidateResponse(name(user), summary.skills(), summary.internship());
    }

    private List<Item> internshipTasks(String batchId, UUID mentorId, String authorization) {
        var account = client.users(Set.of(mentorId)).get(mentorId);
        if (account == null || account.email() == null || account.email().isBlank()) {
            throw new ExternalUnavailableException("Không xác định được email của mentor, vui lòng thử lại.");
        }
        var rows = client.internships(account.email(), authorization).stream()
                .filter(row -> batchId == null || batchId.isBlank() || batchId.equals(row.batchId())).toList();
        var names = client.users(rows.stream().map(EvaluationTaskClient.Internship::userId).toList());
        Map<String, Batch> batchByCode = batches.findAll().stream()
                .collect(Collectors.toMap(Batch::pmCode, Function.identity()));
        var forms = evaluations.findByMentorIdAndContext(mentorId, EvaluationContext.INTERNSHIP);
        Set<UUID> activeTemplates = activeTemplates(EvaluationContext.INTERNSHIP);
        return rows.stream().map(row -> {
            Batch batch = batchByCode.get(row.batchId());
            Evaluation form = batch == null ? null : forms.stream()
                    .filter(e -> e.getUserId().equals(row.userId()) && batch.id().equals(e.getBatchId()))
                    .findFirst().orElse(null);
            return new Item(EvaluationContext.INTERNSHIP, row.userId(), name(names.get(row.userId())), row.batchId(), null,
                    row.batchName() == null ? row.batchId() : row.batchName(), row.topicName(), dueAt(row.endDate(), INTERNSHIP_DUE_DAYS),
                    status(form), form == null ? null : form.getId(),
                    form != null ? form.getTemplateId()
                            : defaultTemplate(batch == null ? null : batch.templateId(), activeTemplates));
        }).toList();
    }

    private List<Item> interviewTasks(UUID mentorId, String authorization) {
        var rows = client.interviewRounds(authorization);
        var names = client.users(rows.stream().map(EvaluationTaskClient.InterviewRound::userId).toList());
        Map<UUID, Evaluation> formByRound = evaluations.findByMentorIdAndContext(mentorId, EvaluationContext.INTERVIEW)
                .stream().filter(e -> e.getInterviewRoundId() != null)
                .collect(Collectors.toMap(Evaluation::getInterviewRoundId, Function.identity()));
        Set<UUID> activeTemplates = activeTemplates(EvaluationContext.INTERVIEW);
        return rows.stream().map(row -> {
            Evaluation form = formByRound.get(row.roundId());
            return new Item(EvaluationContext.INTERVIEW, row.userId(), name(names.get(row.userId())), null, row.roundId(),
                    "Vòng " + row.roundNo() + " · " + row.roundName(), row.jobTitle() + " · " + row.companyName(),
                    dueAt(row.scheduledAt() == null ? null : row.scheduledAt().atZone(ZONE).toLocalDate(), INTERVIEW_DUE_DAYS),
                    status(form), form == null ? null : form.getId(),
                    form != null ? form.getTemplateId() : defaultTemplate(null, activeTemplates));
        }).toList();
    }

    private Set<UUID> activeTemplates(EvaluationContext context) {
        return templates.findByActiveTrueAndContext(context).stream()
                .map(EvaluationTemplate::getId).collect(Collectors.toSet());
    }

    /** Mẫu gắn với đợt nếu còn hoạt động, hoặc mẫu hoạt động duy nhất; còn lại mentor tự chọn. */
    private static UUID defaultTemplate(UUID configured, Set<UUID> active) {
        if (configured != null && active.contains(configured)) {
            return configured;
        }
        return active.size() == 1 ? active.iterator().next() : null;
    }

    private static Status status(Evaluation form) {
        if (form == null) {
            return Status.TODO;
        }
        return form.getStatus() == EvaluationStatus.SUBMITTED ? Status.SUBMITTED : Status.DRAFT;
    }

    private static String name(EvaluationTaskClient.User user) {
        return Objects.requireNonNullElse(user == null ? null : user.fullName(), "Chưa có tên");
    }

    /** Hết ngày thứ {@code days} sau ngày sự kiện, theo giờ Việt Nam. */
    private static Instant dueAt(LocalDate date, int days) {
        return date == null ? null : date.plusDays(days + 1L).atStartOfDay(ZONE).minusSeconds(1).toInstant();
    }
}
