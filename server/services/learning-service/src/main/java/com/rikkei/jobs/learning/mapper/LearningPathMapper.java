package com.rikkei.jobs.learning.mapper;

import com.rikkei.jobs.learning.dto.response.LearningPathHistoryItemResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import com.rikkei.jobs.learning.dto.response.PathCourseResponse;
import com.rikkei.jobs.learning.dto.response.PathProgressResponse;
import com.rikkei.jobs.learning.dto.response.PathStepResponse;
import com.rikkei.jobs.learning.dto.response.RadarSkillResponse;
import com.rikkei.jobs.learning.dto.response.ReadinessResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.dto.response.UncoveredSkillResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.util.PathPlanner;
import com.rikkei.jobs.learning.util.PathProgress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Dựng {@link LearningPathResponse} từ lộ trình, các bước và dữ liệu tra cứu đã nạp sẵn. */
@Component
public class LearningPathMapper {

    private final CourseSuggestionMapper courseSuggestionMapper;

    public LearningPathMapper(CourseSuggestionMapper courseSuggestionMapper) {
        this.courseSuggestionMapper = courseSuggestionMapper;
    }

    /**
     * Dựng phản hồi lộ trình; {@code steps} giữ nguyên thứ tự người gọi truyền vào.
     * Tên và gợi ý bài học lấy từ ánh xạ khớp (skillId, lmsCourseId), thiếu thì dùng mã khoá học.
     */
    public LearningPathResponse toResponse(
            LearningPath path,
            List<LearningPathStep> steps,
            TargetResponse target,
            Integer currentReadiness,
            Map<UUID, SkillRefResponse> skills,
            List<SkillCourseMapping> mappings,
            Map<String, Enrollment> enrollmentsByCourse,
            List<PathPlanner.UncoveredSkill> uncovered) {
        return toDetailResponse(
                path, steps, target, currentReadiness, skills, mappings, enrollmentsByCourse, uncovered, null, null);
    }

    /** Như {@link #toResponse} nhưng kèm radar kỹ năng và cờ đồng bộ ghi danh (đều có thể null). */
    public LearningPathResponse toDetailResponse(
            LearningPath path,
            List<LearningPathStep> steps,
            TargetResponse target,
            Integer currentReadiness,
            Map<UUID, SkillRefResponse> skills,
            List<SkillCourseMapping> mappings,
            Map<String, Enrollment> enrollmentsByCourse,
            List<PathPlanner.UncoveredSkill> uncovered,
            List<RadarSkillResponse> radar,
            Boolean synced) {
        List<PathStepResponse> stepResponses =
                steps.stream().map(s -> step(s, skills, mappings, enrollmentsByCourse)).toList();
        int done = (int) steps.stream().filter(s -> s.getStatus() == StepStatus.DONE).count();
        int total = steps.size();
        List<UncoveredSkillResponse> uncoveredResponses = uncovered.stream()
                .map(u -> new UncoveredSkillResponse(skills.get(u.skillId()), u.reason()))
                .toList();
        return new LearningPathResponse(
                path.getId(),
                path.getStatus(),
                target,
                path.getCreatedAt(),
                new PathProgressResponse(done, total, PathProgress.percent(done, total)),
                new ReadinessResponse(path.getReadinessAtStart(), currentReadiness),
                stepResponses,
                uncoveredResponses,
                radar,
                synced);
    }

    /** Dựng một mục lịch sử lộ trình đã lưu trữ; tiến độ tính từ số bước đã xong và tổng số bước. */
    public LearningPathHistoryItemResponse toHistoryItem(
            LearningPath path, TargetResponse target, int done, int total) {
        return new LearningPathHistoryItemResponse(
                path.getId(),
                target,
                path.getCreatedAt(),
                path.getArchivedAt(),
                path.getReadinessAtStart(),
                new PathProgressResponse(done, total, PathProgress.percent(done, total)));
    }

    private PathStepResponse step(
            LearningPathStep step,
            Map<UUID, SkillRefResponse> skills,
            List<SkillCourseMapping> mappings,
            Map<String, Enrollment> enrollmentsByCourse) {
        SkillCourseMapping mapping = mappings.stream()
                .filter(m -> m.getSkillId().equals(step.getSkillId())
                        && m.getLmsCourseId().equals(step.getLmsCourseId()))
                .findFirst()
                .orElse(null);
        PathCourseResponse course = new PathCourseResponse(
                step.getLmsCourseId(),
                mapping != null ? mapping.getCourseName() : step.getLmsCourseId(),
                mapping != null ? mapping.getLessonHint() : null);
        return new PathStepResponse(
                step.getStepOrder(),
                skills.get(step.getSkillId()),
                step.isMandatory(),
                course,
                step.getStatus(),
                step.getDoneAt(),
                courseSuggestionMapper.summary(enrollmentsByCourse.get(step.getLmsCourseId())));
    }
}
