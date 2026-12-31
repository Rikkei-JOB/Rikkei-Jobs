package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.client.EvaluationTaskClient;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.assessment.dto.request.CancelEvaluationTaskRequest;
import com.rikkei.jobs.assessment.dto.request.CreateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.request.OpenEvaluationTaskRequest;
import com.rikkei.jobs.assessment.dto.response.EvaluationCandidateResponse;
import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.assessment.dto.response.EvaluationTaskListResponse;
import com.rikkei.jobs.assessment.dto.response.EvaluationTaskListResponse.Item;
import com.rikkei.jobs.assessment.dto.response.EvaluationTaskListResponse.Status;
import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.repository.EvaluationBatchRepository;
import com.rikkei.jobs.assessment.repository.EvaluationBatchRepository.Batch;
import com.rikkei.jobs.assessment.repository.EvaluationCancellationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationCancellationRepository.Cancellation;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ForbiddenException;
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

/** Việc cần đánh giá của mentor dựa trên phân công thực tập. */
@Service
public class EvaluationTaskService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int INTERNSHIP_DUE_DAYS = 7;

    private final EvaluationTaskClient client;
    private final EvaluationService evaluationService;
    private final EvaluationRepository evaluations;
    private final EvaluationBatchRepository batches;
    private final EvaluationTemplateRepository templates;
    private final EvaluationCancellationRepository cancellations;

    /** @Lazy như các service khác: test không có DB (AssessmentPingControllerTest) vẫn dựng được context. */
    public EvaluationTaskService(EvaluationTaskClient client, EvaluationService evaluationService,
                                 @Lazy EvaluationRepository evaluations, EvaluationBatchRepository batches,
                                 @Lazy EvaluationTemplateRepository templates,
                                 EvaluationCancellationRepository cancellations) {
        this.client = client;
        this.evaluationService = evaluationService;
        this.evaluations = evaluations;
        this.batches = batches;
        this.templates = templates;
        this.cancellations = cancellations;
    }

    public EvaluationTaskListResponse list(
            EvaluationContext context, String batchId, AuthPrincipal mentor, String authorization) {
        if (context != EvaluationContext.INTERNSHIP) {
            throw new ForbiddenException("Mentor không có quyền truy cập đánh giá phỏng vấn.");
        }
        List<Item> items = internshipTasks(batchId, mentor.getUserId(), authorization).stream()
                .sorted(Comparator.comparing((Item item) -> !item.status().open())
                        .thenComparing(Item::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Item::candidateName))
                .toList();
        return new EvaluationTaskListResponse(
                items, items.stream().filter(item -> item.status().open()).count());
    }

    /** Mở phiếu của một việc: trả phiếu đã có, hoặc tạo phiếu nháp theo mẫu của đợt / mẫu mentor chọn. */
    public EvaluationResponse open(OpenEvaluationTaskRequest request, AuthPrincipal mentor, String authorization) {
        Item task = find(request.context(), request.userId(), request.batchId(), mentor, authorization);
        if (task.evaluationId() != null && task.status() != Status.CANCELLED) {
            return evaluationService.get(task.evaluationId(), mentor);
        }
        UUID templateId = task.templateId() != null ? task.templateId() : request.templateId();
        if (templateId == null) {
            throw new BadRequestException("Chọn mẫu phiếu trước khi bắt đầu đánh giá");
        }
        UUID evaluationBatchId = batches.ensure(task.batchId()).id();
        var draft = new CreateEvaluationRequest(templateId, task.userId(), EvaluationContext.INTERNSHIP,
                evaluationBatchId, null, null, null);
        try {
            return evaluationService.createForTask(draft, mentor);
        } catch (DataIntegrityViolationException ex) {
            // Hai tab cùng mở một phiếu: tab kia vừa tạo xong, lần gọi này trả lại phiếu đó.
            return evaluationService.createForTask(draft, mentor);
        }
    }

    /** Hủy một việc TODO hoặc DRAFT; service phiếu kiểm lại phân công và trạng thái dưới khóa. */
    public void cancel(CancelEvaluationTaskRequest request, AuthPrincipal mentor, String authorization) {
        Item task = find(request.context(), request.userId(), request.batchId(), mentor, authorization);
        evaluationService.cancelTask(task.userId(), batches.ensure(task.batchId()).id(), request.reason(), mentor);
    }

    private Item find(EvaluationContext context, UUID userId, String batchId, AuthPrincipal mentor, String authorization) {
        return list(context, null, mentor, authorization).items().stream()
                .filter(item -> item.userId().equals(userId) && item.batchId().equals(batchId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy người cần đánh giá"));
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
        var cancelled = cancellations.findByMentorId(mentorId);
        Set<UUID> activeTemplates = activeTemplates(EvaluationContext.INTERNSHIP);
        return rows.stream().map(row -> {
            Batch batch = batchByCode.get(row.batchId());
            Evaluation form = batch == null ? null : forms.stream()
                    .filter(e -> e.getUserId().equals(row.userId()) && batch.id().equals(e.getBatchId()))
                    .findFirst().orElse(null);
            Cancellation cancellation = batch == null ? null : cancelled.stream()
                    .filter(c -> c.userId().equals(row.userId()) && batch.id().equals(c.batchId()))
                    .findFirst().orElse(null);
            return new Item(EvaluationContext.INTERNSHIP, row.userId(), name(names.get(row.userId())), row.batchId(), null,
                    row.batchName() == null ? row.batchId() : row.batchName(), row.topicName(), dueAt(row.endDate(), INTERNSHIP_DUE_DAYS),
                    status(form, cancellation), form == null ? null : form.getId(),
                    form != null ? form.getTemplateId()
                            : defaultTemplate(batch == null ? null : batch.templateId(), activeTemplates),
                    cancellation == null ? null : cancellation.reason(),
                    cancellation == null ? null : cancellation.cancelledAt());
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

    private static Status status(Evaluation form, Cancellation cancellation) {
        if (cancellation != null) {
            return Status.CANCELLED;
        }
        return form == null ? Status.TODO : Status.valueOf(form.getStatus().name());
    }

    private static String name(EvaluationTaskClient.User user) {
        return Objects.requireNonNullElse(user == null ? null : user.fullName(), "Chưa có tên");
    }

    /** Hết ngày thứ {@code days} sau ngày sự kiện, theo giờ Việt Nam. */
    private static Instant dueAt(LocalDate date, int days) {
        return date == null ? null : date.plusDays(days + 1L).atStartOfDay(ZONE).minusSeconds(1).toInstant();
    }
}
