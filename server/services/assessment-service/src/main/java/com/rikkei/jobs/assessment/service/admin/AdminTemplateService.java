package com.rikkei.jobs.assessment.service.admin;

import com.rikkei.jobs.assessment.client.ChangeLogClient;
import com.rikkei.jobs.assessment.client.ChangeLogClient.Change;
import com.rikkei.jobs.assessment.config.EvaluationValidationException;
import com.rikkei.jobs.assessment.dto.admin.AdminTemplateDtos.AdminCriterionView;
import com.rikkei.jobs.assessment.dto.admin.AdminTemplateDtos.AdminTemplateView;
import com.rikkei.jobs.assessment.dto.admin.AdminTemplateDtos.CriterionRequest;
import com.rikkei.jobs.assessment.dto.admin.AdminTemplateDtos.DeleteTemplateResult;
import com.rikkei.jobs.assessment.dto.admin.AdminTemplateDtos.TemplateRequest;
import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.repository.EvaluationCriterionRepository;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentRepository;
import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADMIN quản lý mẫu phiếu của DG-01 (NT-12). Điểm của phiếu đã chấm trỏ thẳng tới id tiêu chí, nên mẫu đã có phiếu
 * chỉ đổi được tên, vị trí, bật/tắt; muốn đổi tiêu chí thì nhân bản thành mẫu mới. Mọi thay đổi ghi change_logs của
 * profile-service trong cùng request: ghi nhật ký lỗi thì rollback.
 */
@Service
public class AdminTemplateService {
    private final EvaluationTemplateRepository templates;
    private final EvaluationCriterionRepository criteria;
    private final EvaluationRepository evaluations;
    private final SelfAssessmentRepository selfAssessments;
    private final ChangeLogClient changeLog;

    /** @Lazy như các service khác: test không có DB (AssessmentPingControllerTest) vẫn dựng được context. */
    public AdminTemplateService(@Lazy EvaluationTemplateRepository templates, @Lazy EvaluationCriterionRepository criteria,
                                @Lazy EvaluationRepository evaluations, @Lazy SelfAssessmentRepository selfAssessments,
                                ChangeLogClient changeLog) {
        this.templates = templates;
        this.criteria = criteria;
        this.evaluations = evaluations;
        this.selfAssessments = selfAssessments;
        this.changeLog = changeLog;
    }

    @Transactional(readOnly = true)
    public List<AdminTemplateView> list() {
        List<EvaluationTemplate> all = templates.findAll().stream()
                .sorted(Comparator.comparing(EvaluationTemplate::isActive).reversed()
                        .thenComparing(EvaluationTemplate::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        if (all.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<EvaluationCriterion>> byTemplate = criteria
                .findByTemplateIdIn(all.stream().map(EvaluationTemplate::getId).toList()).stream()
                .collect(Collectors.groupingBy(EvaluationCriterion::getTemplateId));
        return all.stream().map(t -> view(t, byTemplate.getOrDefault(t.getId(), List.of()))).toList();
    }

    @Transactional(readOnly = true)
    public AdminTemplateView get(UUID id) {
        return view(find(id), criteria.findByTemplateId(id));
    }

    @Transactional
    public AdminTemplateView create(TemplateRequest request, String bearer) {
        String name = request.name().strip();
        if (templates.existsByNameIgnoreCase(name)) {
            throw new ConflictException("Đã có mẫu phiếu tên \"" + name + "\".");
        }
        validateCriteria(request.criteria());
        EvaluationTemplate template = new EvaluationTemplate();
        template.setName(name);
        template.setPosition(blankToNull(request.position()));
        template.setTargetPositionCode(normalizePositionCode(request.targetPositionCode()));
        template.setContext(request.context());
        template.setActive(request.active() == null || request.active());
        template = templates.saveAndFlush(template);
        List<EvaluationCriterion> saved = saveCriteria(template.getId(), request.criteria());

        List<Change> changes = new ArrayList<>();
        changes.add(new Change("name", null, template.getName()));
        changes.add(new Change("position", null, template.getPosition()));
        changes.add(new Change("targetPositionCode", null, template.getTargetPositionCode()));
        changes.add(new Change("context", null, template.getContext().name()));
        changes.add(new Change("active", null, String.valueOf(template.isActive())));
        changes.add(new Change("criteria", null, summary(saved)));
        changeLog.record(template.getId().toString(), request.reason(), withoutNoop(changes), bearer);
        return view(template, saved);
    }

    @Transactional
    public AdminTemplateView update(UUID id, TemplateRequest request, String bearer) {
        EvaluationTemplate template = find(id);
        String name = request.name().strip();
        if (templates.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ConflictException("Đã có mẫu phiếu tên \"" + name + "\".");
        }
        validateCriteria(request.criteria());
        boolean inUse = inUse(id);
        List<EvaluationCriterion> current = sorted(criteria.findByTemplateId(id));
        boolean criteriaChanged = !summary(current).equals(summaryOf(request.criteria()));
        if (inUse && criteriaChanged) {
            throw new ConflictException("Mẫu phiếu đã được dùng để chấm nên không đổi được tiêu chí. "
                    + "Hãy nhân bản thành mẫu mới rồi tắt mẫu này.");
        }
        if (inUse && template.getContext() != request.context()) {
            throw new ConflictException("Mẫu phiếu đã được dùng để chấm nên không đổi được bối cảnh đánh giá.");
        }

        boolean active = request.active() == null ? template.isActive() : request.active();
        String position = blankToNull(request.position());
        String targetPositionCode = request.targetPositionCode() == null
                ? template.getTargetPositionCode()
                : normalizePositionCode(request.targetPositionCode());
        List<Change> changes = new ArrayList<>();
        changes.add(new Change("name", template.getName(), name));
        changes.add(new Change("position", template.getPosition(), position));
        changes.add(new Change("targetPositionCode", template.getTargetPositionCode(), targetPositionCode));
        changes.add(new Change("context", template.getContext().name(), request.context().name()));
        changes.add(new Change("active", String.valueOf(template.isActive()), String.valueOf(active)));
        template.setName(name);
        template.setPosition(position);
        template.setTargetPositionCode(targetPositionCode);
        template.setContext(request.context());
        template.setActive(active);
        templates.save(template);

        List<EvaluationCriterion> result = current;
        if (criteriaChanged) {
            String before = summary(current);
            criteria.deleteByTemplateId(id);
            criteria.flush();
            result = saveCriteria(id, request.criteria());
            changes.add(new Change("criteria", before, summary(result)));
        }
        changeLog.record(id.toString(), request.reason(), withoutNoop(changes), bearer);
        return view(template, result);
    }

    /** Chưa có phiếu nào thì xoá hẳn; đã có thì chỉ tắt để phiếu cũ vẫn đọc được. */
    @Transactional
    public DeleteTemplateResult delete(UUID id, String reason, String bearer) {
        EvaluationTemplate template = find(id);
        if (inUse(id)) {
            if (template.isActive()) {
                template.setActive(false);
                templates.save(template);
                changeLog.record(id.toString(), reason, List.of(new Change("active", "true", "false")), bearer);
            }
            return new DeleteTemplateResult(id, false, true,
                    "Mẫu phiếu " + template.getName() + " đã được dùng để chấm nên chỉ tắt, phiếu cũ giữ nguyên.");
        }
        String before = summary(criteria.findByTemplateId(id));
        criteria.deleteByTemplateId(id);
        criteria.flush();
        templates.delete(template);
        templates.flush();
        changeLog.record(id.toString(), reason, List.of(
                new Change("name", template.getName(), null),
                new Change("criteria", before, null)), bearer);
        return new DeleteTemplateResult(id, true, false, "Đã xoá mẫu phiếu " + template.getName() + ".");
    }

    private EvaluationTemplate find(UUID id) {
        return templates.findById(id).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy mẫu phiếu."));
    }

    private static void validateCriteria(List<CriterionRequest> requested) {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < requested.size(); i++) {
            String code = requested.get(i).skillCode().strip().toUpperCase(Locale.ROOT);
            if (!seen.add(code)) {
                throw new EvaluationValidationException("Mỗi kỹ năng chỉ có một tiêu chí trong mẫu phiếu.",
                        Map.of("criteria[" + i + "].skillCode", "Kỹ năng " + code + " đã có tiêu chí khác"));
            }
        }
    }

    private List<EvaluationCriterion> saveCriteria(UUID templateId, List<CriterionRequest> requested) {
        List<EvaluationCriterion> rows = new ArrayList<>();
        for (int i = 0; i < requested.size(); i++) {
            CriterionRequest c = requested.get(i);
            EvaluationCriterion row = new EvaluationCriterion();
            row.setTemplateId(templateId);
            row.setSkillCode(c.skillCode().strip().toUpperCase(Locale.ROOT));
            row.setDescription(c.description().strip());
            row.setWeight(c.weight());
            row.setSortOrder(i + 1);
            rows.add(row);
        }
        return criteria.saveAllAndFlush(rows);
    }

    private static List<EvaluationCriterion> sorted(List<EvaluationCriterion> rows) {
        return rows.stream().sorted(Comparator.comparingInt(EvaluationCriterion::getSortOrder)
                .thenComparing(EvaluationCriterion::getId)).toList();
    }

    /** Dạng chữ của danh sách tiêu chí, dùng để so sánh và ghi nhật ký: "JAVA ×1: mô tả; SQL ×2: mô tả". */
    private static String summary(List<EvaluationCriterion> rows) {
        return sorted(rows).stream().map(c -> line(c.getSkillCode(), c.getWeight(), c.getDescription()))
                .collect(Collectors.joining("; "));
    }

    private static String summaryOf(List<CriterionRequest> rows) {
        return rows.stream().map(c -> line(c.skillCode().strip().toUpperCase(Locale.ROOT), c.weight(),
                c.description().strip())).collect(Collectors.joining("; "));
    }

    private static String line(String code, BigDecimal weight, String description) {
        BigDecimal w = weight.stripTrailingZeros();
        return code + " ×" + (w.scale() < 0 ? w.setScale(0) : w).toPlainString() + ": " + description;
    }

    private static List<Change> withoutNoop(List<Change> changes) {
        return changes.stream().filter(c -> !Objects.equals(c.oldValue(), c.newValue())).toList();
    }

    private boolean inUse(UUID id) {
        return evaluations.existsByTemplateId(id) || selfAssessments.existsByTemplateId(id);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String normalizePositionCode(String value) {
        return value == null || value.isBlank() ? null : value.strip().toUpperCase(Locale.ROOT);
    }

    private AdminTemplateView view(EvaluationTemplate t, List<EvaluationCriterion> rows) {
        return new AdminTemplateView(t.getId(), t.getName(), t.getPosition(), t.getTargetPositionCode(),
                t.getContext(), t.isActive(), inUse(t.getId()),
                sorted(rows).stream().map(c -> new AdminCriterionView(c.getId(), c.getSkillCode(), c.getDescription(),
                        c.getWeight(), c.getSortOrder())).toList());
    }
}
