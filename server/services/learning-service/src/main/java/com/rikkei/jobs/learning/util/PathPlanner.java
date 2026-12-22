package com.rikkei.jobs.learning.util;

import com.rikkei.jobs.learning.dto.response.UncoveredReason;
import com.rikkei.jobs.learning.entity.SkillLevel;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Chọn và sắp thứ tự các bước của lộ trình học. Lớp thuần Java, không Spring, không trạng thái.
 *
 * <p>Kỹ năng bắt buộc đi trước, rồi khoảng thiếu giảm dần, hoà thì mã tăng dần. Mỗi kỹ năng lấy tối đa
 * {@value #MAX_COURSES_PER_SKILL} khoá chưa dùng; một khoá chỉ xuất hiện một lần trong cả lộ trình.
 */
public final class PathPlanner {

    private static final int MAX_COURSES_PER_SKILL = 2;

    /** Bắt buộc trước; gap giảm dần (compareTo, nên 30.0 và 30.00 là hoà); code tăng dần. */
    private static final Comparator<PlanSkill> SKILL_ORDER = Comparator
            .comparing(PlanSkill::mandatory, Comparator.reverseOrder())
            .thenComparing(PlanSkill::gap, Comparator.reverseOrder())
            .thenComparing(PlanSkill::code);

    /** Bậc thấp trước, hoà thì mã khoá tăng dần. */
    private static final Comparator<PlanCourse> COURSE_ORDER = Comparator
            .comparingInt((PlanCourse c) -> c.levelFrom().ordinal())
            .thenComparing(PlanCourse::lmsCourseId);

    private PathPlanner() {
    }

    /** Khoá khớp bậc của một kỹ năng. */
    public record PlanCourse(String lmsCourseId, SkillLevel levelFrom) {
    }

    /** Kỹ năng còn thiếu cùng các khoá khớp bậc. */
    public record PlanSkill(UUID skillId, String code, boolean mandatory, BigDecimal gap, List<PlanCourse> courses) {
    }

    /** Một bước của lộ trình; order bắt đầu từ 1. */
    public record PlannedStep(int order, UUID skillId, String lmsCourseId, boolean mandatory) {
    }

    /** Kỹ năng không vào được bước nào, kèm lý do. */
    public record UncoveredSkill(UUID skillId, UncoveredReason reason) {
    }

    /** Kết quả lập lộ trình. */
    public record PathPlan(List<PlannedStep> steps, List<UncoveredSkill> uncovered) {
    }

    /** Lập lộ trình từ các kỹ năng còn thiếu; không thay đổi danh sách đầu vào. */
    public static PathPlan plan(List<PlanSkill> skills) {
        List<PlanSkill> sorted = new ArrayList<>(skills);
        sorted.sort(SKILL_ORDER);

        Set<String> used = new HashSet<>();
        List<PlannedStep> steps = new ArrayList<>();
        List<UncoveredSkill> uncovered = new ArrayList<>();
        int order = 1;

        for (PlanSkill skill : sorted) {
            List<PlanCourse> picked = skill.courses().stream()
                    .filter(c -> !used.contains(c.lmsCourseId()))
                    .sorted(COURSE_ORDER)
                    .limit(MAX_COURSES_PER_SKILL)
                    .toList();
            if (picked.isEmpty()) {
                UncoveredReason reason = skill.courses().isEmpty()
                        ? UncoveredReason.NO_COURSE
                        : UncoveredReason.SHARED_COURSE;
                uncovered.add(new UncoveredSkill(skill.skillId(), reason));
                continue;
            }
            for (PlanCourse course : picked) {
                used.add(course.lmsCourseId());
                steps.add(new PlannedStep(order++, skill.skillId(), course.lmsCourseId(), skill.mandatory()));
            }
        }
        return new PathPlan(List.copyOf(steps), List.copyOf(uncovered));
    }
}
