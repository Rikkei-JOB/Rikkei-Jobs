package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionItemResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionResponse;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapDetail;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathHistoryItemResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathHistoryResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import com.rikkei.jobs.learning.dto.response.RadarSkillResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.entity.TargetPosition;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.mapper.GapAnalysisMapper;
import com.rikkei.jobs.learning.mapper.LearningPathMapper;
import com.rikkei.jobs.learning.mapper.TargetMapper;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.LearningPathRepository;
import com.rikkei.jobs.learning.repository.LearningPathStepRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.repository.TargetPositionRepository;
import com.rikkei.jobs.learning.service.CourseSuggestionService;
import com.rikkei.jobs.learning.service.EnrollmentRefreshService;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import com.rikkei.jobs.learning.service.LearningPathService;
import com.rikkei.jobs.learning.service.LearningPathWriter;
import com.rikkei.jobs.learning.util.PathPlanner;
import com.rikkei.jobs.learning.util.UncoveredResolver;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Triển khai sinh lộ trình học. Cố ý KHÔNG dùng {@code @Transactional}: có HTTP sang profile-service/LMS;
 * phần ghi DB nằm trọn trong transaction của {@link LearningPathWriter}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LearningPathServiceImpl implements LearningPathService {

    private final LearningPathRepository learningPathRepository;
    private final GapAnalysisService gapAnalysisService;
    private final CourseSuggestionService courseSuggestionService;
    private final EnrollmentRepository enrollmentRepository;
    private final SkillCourseMappingRepository skillCourseMappingRepository;
    private final LearningPathWriter writer;
    private final LearningPathMapper mapper;
    private final LearningPathStepRepository stepRepository;
    private final EnrollmentRefreshService enrollmentRefreshService;
    private final LearningPathReconciler reconciler;
    private final SkillCatalogClient catalogClient;
    private final GapAnalysisMapper gapAnalysisMapper;
    private final TargetPositionRepository targetPositionRepository;
    private final TargetMapper targetMapper;

    @Override
    public LearningPathResponse create(UUID userId, String authorization) {
        // Đối chiếu trước để lộ trình vừa hoàn thành (hoặc lệch mục tiêu) được nhận ra.
        reconciler.reconcile(userId);

        // Lộ trình ACTIVE còn bước chưa DONE thì dừng sớm, chưa tốn lượt gọi phân tích.
        // Lộ trình đã DONE hết sẽ được writer lưu trữ trong cùng transaction với việc tạo lộ trình mới.
        Optional<LearningPath> active = learningPathRepository.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE);
        if (active.isPresent() && stepRepository.findByPathIdOrderByStepOrder(active.get().getId()).stream()
                .anyMatch(s -> s.getStatus() != StepStatus.DONE)) {
            throw new LearningException(LearningErrorCode.LEARNING_PATH_ACTIVE);
        }

        // Lỗi phân tích (chưa đặt mục tiêu, dịch vụ ngoài...) được để lan ra.
        GapAnalysisResponse gap = gapAnalysisService.analyze(userId, authorization, null);
        if (gap.items().isEmpty()) {
            throw new LearningException(LearningErrorCode.NO_LEARNING_STEPS);
        }

        CourseSuggestionResponse suggestions = courseSuggestionService.suggestionsFor(userId, gap);
        Map<UUID, CourseSuggestionItemResponse> suggestionBySkill = new HashMap<>();
        for (CourseSuggestionItemResponse item : suggestions.items()) {
            suggestionBySkill.putIfAbsent(item.skill().id(), item);
        }

        List<PathPlanner.PlanSkill> planSkills = gap.items().stream()
                .map(item -> toPlanSkill(item, suggestionBySkill.get(item.skill().id())))
                .toList();
        PathPlanner.PathPlan plan = PathPlanner.plan(planSkills);
        if (plan.steps().isEmpty()) {
            throw new LearningException(LearningErrorCode.NO_LEARNING_STEPS);
        }

        // Danh sách đã sắp mới nhất trước nên putIfAbsent giữ bản ghi danh mới nhất của mỗi khoá.
        Map<String, Enrollment> enrollmentsByCourse = new HashMap<>();
        for (Enrollment enrollment : enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId)) {
            enrollmentsByCourse.putIfAbsent(enrollment.getLmsCourseId(), enrollment);
        }

        LearningPathWriter.CreatedPath created;
        try {
            created = writer.create(userId, gap.target().type(), gap.target().id(), gap.readiness(),
                    plan.steps(), enrollmentsByCourse, active.map(LearningPath::getId).orElse(null));
        } catch (DataIntegrityViolationException e) {
            // Hai yêu cầu đồng thời: khoá duy nhất active_user_id chặn yêu cầu đến sau.
            throw new LearningException(LearningErrorCode.LEARNING_PATH_ACTIVE);
        }

        Map<UUID, SkillRefResponse> skills = new LinkedHashMap<>();
        for (GapItemResponse item : gap.items()) {
            skills.putIfAbsent(item.skill().id(), item.skill());
        }
        List<SkillCourseMapping> mappings = skillCourseMappingRepository.findBySkillIdIn(
                plan.steps().stream().map(PathPlanner.PlannedStep::skillId).distinct().toList());

        return mapper.toResponse(created.path(), created.steps(), gap.target(), gap.readiness(),
                skills, mappings, enrollmentsByCourse, plan.uncovered());
    }

    @Override
    public LearningPathResponse get(UUID userId, String authorization) {
        // (0) Đối chiếu trước để lộ trình lệch mục tiêu được lưu trữ và trả 404 ngay.
        reconciler.reconcile(userId);

        // (1) Chưa có lộ trình ACTIVE thì dừng ngay, chưa gọi LMS.
        LearningPath path = learningPathRepository.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE)
                .orElseThrow(() -> new LearningException(LearningErrorCode.LEARNING_PATH_NOT_FOUND));

        // (2) Đồng bộ ghi danh tốt nhất có thể: lỗi LMS/identity không làm GET thất bại.
        boolean synced = true;
        try {
            enrollmentRefreshService.sync(userId);
        } catch (LearningException | ResourceNotFoundException e) {
            synced = false;
            log.warn("Đồng bộ ghi danh thất bại cho user {}: {}", userId, e.getMessage());
        } catch (RuntimeException e) {
            synced = false;
            log.warn("Đồng bộ ghi danh gặp lỗi không lường trước cho user {}", userId, e);
        }

        // (3) Cập nhật trạng thái bước theo ghi danh (chỉ DB, có transaction riêng).
        reconciler.reconcile(userId);

        // (4) Đọc bước, ghi danh, ánh xạ khoá học.
        List<LearningPathStep> steps = stepRepository.findByPathIdOrderByStepOrder(path.getId());
        Map<String, Enrollment> enrollmentsByCourse = new HashMap<>();
        for (Enrollment enrollment : enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId)) {
            enrollmentsByCourse.putIfAbsent(enrollment.getLmsCourseId(), enrollment);
        }
        List<UUID> stepSkillIds = steps.stream().map(LearningPathStep::getSkillId).distinct().toList();
        Set<UUID> pathSkillIds = new HashSet<>(stepSkillIds);
        Set<String> pathCourseIds = new HashSet<>();
        steps.forEach(s -> pathCourseIds.add(s.getLmsCourseId()));

        // (5) Phân tích khoảng thiếu; lỗi profile -> bỏ phần đo lường, giữ các bước.
        GapDetail detail = null;
        try {
            detail = gapAnalysisService.analyzeDetailed(userId, authorization);
        } catch (LearningException | ResourceNotFoundException e) {
            log.warn("Không phân tích được khoảng thiếu cho user {}: {}", userId, e.getMessage());
        } catch (RuntimeException e) {
            // Lỗi không lường trước từ profile/catalog không được làm hỏng GET: vẫn trả các bước.
            log.warn("Phân tích khoảng thiếu gặp lỗi không lường trước cho user {}", userId, e);
        }

        // (6) Danh mục kỹ năng: lấy từ phân tích, không có thì thử gọi riêng, lỗi thì map rỗng.
        Map<UUID, CatalogSkill> catalog;
        if (detail != null) {
            catalog = detail.catalog();
        } else {
            try {
                catalog = catalogClient.catalog();
            } catch (RuntimeException e) {
                log.warn("Không lấy được danh mục kỹ năng: {}", e.getMessage());
                catalog = Map.of();
            }
        }

        // (7) Phần đo lường chỉ có khi phân tích thành công.
        Integer currentReadiness = null;
        List<RadarSkillResponse> radar = null;
        List<PathPlanner.UncoveredSkill> uncovered = List.of();
        TargetResponse target = new TargetResponse(path.getTargetType(), path.getTargetId(), null);
        List<GapItemResponse> missing = List.of();
        if (detail != null) {
            GapAnalysisResponse analysis = detail.analysis();
            currentReadiness = analysis.readiness();
            radar = detail.radar();
            target = analysis.target();
            missing = analysis.items();
        }

        List<UUID> allSkillIds = new ArrayList<>(stepSkillIds);
        missing.stream().map(i -> i.skill().id()).filter(id -> !pathSkillIds.contains(id)).forEach(allSkillIds::add);
        List<SkillCourseMapping> mappings = allSkillIds.isEmpty()
                ? List.of()
                : skillCourseMappingRepository.findBySkillIdIn(allSkillIds);
        if (detail != null) {
            Map<UUID, List<SkillCourseMapping>> mappingsBySkill = new HashMap<>();
            for (SkillCourseMapping m : mappings) {
                mappingsBySkill.computeIfAbsent(m.getSkillId(), k -> new ArrayList<>()).add(m);
            }
            uncovered = UncoveredResolver.resolve(missing, pathSkillIds, pathCourseIds, mappingsBySkill);
        }

        Map<UUID, SkillRefResponse> skills = new LinkedHashMap<>();
        for (UUID id : allSkillIds) {
            skills.putIfAbsent(id, gapAnalysisMapper.skillRef(id, catalog));
        }

        // (8) Dựng phản hồi.
        return mapper.toDetailResponse(path, steps, target, currentReadiness, skills, mappings,
                enrollmentsByCourse, uncovered, radar, synced);
    }

    @Override
    public LearningPathHistoryResponse history(UUID userId) {
        // (1) Lộ trình đã lưu trữ, mới nhất trước; không có thì dừng sớm.
        List<LearningPath> paths = learningPathRepository
                .findTop50ByUserIdAndStatusOrderByArchivedAtDescCreatedAtDesc(userId, LearningPathStatus.ARCHIVED);
        if (paths.isEmpty()) {
            return new LearningPathHistoryResponse(List.of());
        }

        // (2) Nạp bước một lượt rồi đếm tổng và số bước đã xong theo từng lộ trình.
        List<UUID> pathIds = paths.stream().map(LearningPath::getId).toList();
        Map<UUID, int[]> counts = new HashMap<>();
        for (LearningPathStep step : stepRepository.findByPathIdIn(pathIds)) {
            int[] c = counts.computeIfAbsent(step.getPathId(), k -> new int[2]);
            c[1]++;
            if (step.getStatus() == StepStatus.DONE) {
                c[0]++;
            }
        }

        // (3) Tên vị trí nạp một lượt từ target_positions; JD không gọi HTTP nên tên để null.
        List<UUID> positionIds = paths.stream()
                .filter(p -> p.getTargetType() == TargetType.POSITION)
                .map(LearningPath::getTargetId)
                .distinct()
                .toList();
        Map<UUID, TargetPosition> positions = new HashMap<>();
        if (!positionIds.isEmpty()) {
            for (TargetPosition position : targetPositionRepository.findAllById(positionIds)) {
                positions.put(position.getId(), position);
            }
        }

        // (4) Dựng từng mục, giữ thứ tự của repository.
        List<LearningPathHistoryItemResponse> items = paths.stream().map(p -> {
            TargetPosition position = p.getTargetType() == TargetType.POSITION
                    ? positions.get(p.getTargetId())
                    : null;
            TargetResponse target = position != null
                    ? targetMapper.toTarget(position)
                    : new TargetResponse(p.getTargetType(), p.getTargetId(), null);
            int[] c = counts.getOrDefault(p.getId(), new int[2]);
            return mapper.toHistoryItem(p, target, c[0], c[1]);
        }).toList();
        return new LearningPathHistoryResponse(items);
    }

    private static PathPlanner.PlanSkill toPlanSkill(GapItemResponse item, CourseSuggestionItemResponse suggestion) {
        List<PathPlanner.PlanCourse> courses = suggestion == null
                ? List.of()
                : suggestion.courses().stream()
                        .map(c -> new PathPlanner.PlanCourse(c.lmsCourseId(), c.levelFrom()))
                        .toList();
        return new PathPlanner.PlanSkill(item.skill().id(), item.skill().code(), item.mandatory(), item.gap(), courses);
    }
}
