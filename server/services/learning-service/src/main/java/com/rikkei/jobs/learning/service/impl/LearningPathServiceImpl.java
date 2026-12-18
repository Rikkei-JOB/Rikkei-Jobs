package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.learning.dto.response.CourseSuggestionItemResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionResponse;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.mapper.LearningPathMapper;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.LearningPathRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.service.CourseSuggestionService;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import com.rikkei.jobs.learning.service.LearningPathService;
import com.rikkei.jobs.learning.service.LearningPathWriter;
import com.rikkei.jobs.learning.util.PathPlanner;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Triển khai sinh lộ trình học. Cố ý KHÔNG dùng {@code @Transactional}: có HTTP sang profile-service/LMS;
 * phần ghi DB nằm trọn trong transaction của {@link LearningPathWriter}.
 */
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

    @Override
    public LearningPathResponse create(UUID userId, String authorization) {
        // Đã có lộ trình ACTIVE thì dừng sớm, chưa tốn lượt gọi phân tích.
        if (learningPathRepository.existsByUserIdAndStatus(userId, LearningPathStatus.ACTIVE)) {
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
                    plan.steps(), enrollmentsByCourse);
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

    private static PathPlanner.PlanSkill toPlanSkill(GapItemResponse item, CourseSuggestionItemResponse suggestion) {
        List<PathPlanner.PlanCourse> courses = suggestion == null
                ? List.of()
                : suggestion.courses().stream()
                        .map(c -> new PathPlanner.PlanCourse(c.lmsCourseId(), c.levelFrom()))
                        .toList();
        return new PathPlanner.PlanSkill(item.skill().id(), item.skill().code(), item.mandatory(), item.gap(), courses);
    }
}
