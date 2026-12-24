package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.dto.response.CourseOptionResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionItemResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionResponse;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.entity.SkillLevel;
import com.rikkei.jobs.learning.mapper.CourseSuggestionMapper;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.service.CourseSuggestionService;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Triển khai gợi ý khoá học. Cố ý KHÔNG dùng {@code @Transactional}: có gọi HTTP sang LMS,
 * không giữ kết nối DB trong lúc chờ dịch vụ ngoài.
 */
@Service
@RequiredArgsConstructor
public class CourseSuggestionServiceImpl implements CourseSuggestionService {

    private final GapAnalysisService gapAnalysisService;
    private final SkillCourseMappingRepository mappingRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final LmsCourseClient lmsCourseClient;
    private final CourseSuggestionMapper mapper;

    @Override
    public CourseSuggestionResponse suggestions(UUID userId, String authorization) {
        GapAnalysisResponse gap = gapAnalysisService.analyze(userId, authorization, null);
        return suggestionsFor(userId, gap);
    }

    @Override
    public CourseSuggestionResponse suggestionsFor(UUID userId, GapAnalysisResponse gap) {
        List<GapItemResponse> gapItems = gap.items();
        if (gapItems.isEmpty()) {
            return mapper.response(gap.target(), List.of());
        }

        // Bước 2: tra ánh xạ một lần cho mọi kỹ năng, giữ các mapping khớp bậc hiện tại.
        List<UUID> skillIds = gapItems.stream().map(i -> i.skill().id()).distinct().toList();
        Map<UUID, List<SkillCourseMapping>> mappingsBySkill = new HashMap<>();
        for (SkillCourseMapping mapping : mappingRepository.findBySkillIdIn(skillIds)) {
            mappingsBySkill.computeIfAbsent(mapping.getSkillId(), k -> new ArrayList<>()).add(mapping);
        }

        List<SkillLevel> levels = new ArrayList<>(gapItems.size());
        List<List<SkillCourseMapping>> matched = new ArrayList<>(gapItems.size());
        boolean anyMatch = false;
        for (GapItemResponse item : gapItems) {
            // Khoan dung với điểm bất thường từ phân tích khoảng thiếu để không trả 500 cho cả trang gợi ý.
            SkillLevel level = SkillLevel.fromScoreLenient(item.current());
            levels.add(level);
            List<SkillCourseMapping> fit = mappingsBySkill.getOrDefault(item.skill().id(), List.of()).stream()
                    .filter(m -> m.getLevelFrom().ordinal() <= level.ordinal()
                            && level.ordinal() <= m.getLevelTo().ordinal())
                    .toList();
            matched.add(fit);
            anyMatch |= !fit.isEmpty();
        }

        // Không có khoá nào khớp bậc: không cần gọi LMS.
        if (!anyMatch) {
            return assemble(gap, gapItems, levels, noCourses(gapItems.size()));
        }

        // Bước 3: một lần gọi LMS; khoá không có trên mock bị bỏ, xếp theo thứ tự trên mock.
        List<LmsCourse> lmsCourses = lmsCourseClient.courses();
        Map<String, LmsCourse> courseById = new LinkedHashMap<>();
        Map<String, Integer> orderById = new HashMap<>();
        for (LmsCourse course : lmsCourses) {
            if (courseById.putIfAbsent(course.courseId(), course) == null) {
                orderById.put(course.courseId(), orderById.size());
            }
        }

        // Bước 4: ghi danh của chính người gọi, một lần.
        Map<String, Enrollment> enrollmentByCourse = new HashMap<>();
        for (Enrollment enrollment : enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId)) {
            enrollmentByCourse.putIfAbsent(enrollment.getLmsCourseId(), enrollment);
        }

        List<List<CourseOptionResponse>> coursesPerItem = new ArrayList<>(gapItems.size());
        for (List<SkillCourseMapping> fit : matched) {
            List<CourseOptionResponse> options = fit.stream()
                    .filter(m -> courseById.containsKey(m.getLmsCourseId()))
                    .sorted(Comparator
                            .comparingInt((SkillCourseMapping m) -> orderById.get(m.getLmsCourseId()))
                            .thenComparing(SkillCourseMapping::getLmsCourseId))
                    .map(m -> mapper.option(
                            m,
                            courseById.get(m.getLmsCourseId()).name(),
                            enrollmentByCourse.get(m.getLmsCourseId())))
                    .toList();
            coursesPerItem.add(options);
        }
        return assemble(gap, gapItems, levels, coursesPerItem);
    }

    private CourseSuggestionResponse assemble(
            GapAnalysisResponse gap,
            List<GapItemResponse> gapItems,
            List<SkillLevel> levels,
            List<List<CourseOptionResponse>> coursesPerItem) {
        List<CourseSuggestionItemResponse> items = new ArrayList<>(gapItems.size());
        for (int i = 0; i < gapItems.size(); i++) {
            items.add(mapper.item(gapItems.get(i), levels.get(i), coursesPerItem.get(i)));
        }
        return mapper.response(gap.target(), items);
    }

    private static List<List<CourseOptionResponse>> noCourses(int size) {
        List<List<CourseOptionResponse>> empty = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            empty.add(List.of());
        }
        return empty;
    }
}
