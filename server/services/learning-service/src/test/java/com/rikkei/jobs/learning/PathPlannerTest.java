package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.dto.response.UncoveredReason;
import com.rikkei.jobs.learning.entity.SkillLevel;
import com.rikkei.jobs.learning.util.PathPlanner;
import com.rikkei.jobs.learning.util.PathPlanner.PathPlan;
import com.rikkei.jobs.learning.util.PathPlanner.PlanCourse;
import com.rikkei.jobs.learning.util.PathPlanner.PlanSkill;
import com.rikkei.jobs.learning.util.PathPlanner.PlannedStep;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PathPlannerTest {

    private static PlanCourse course(String id, SkillLevel level) {
        return new PlanCourse(id, level);
    }

    private static PlanSkill skill(UUID id, String code, boolean mandatory, String gap, PlanCourse... courses) {
        return new PlanSkill(id, code, mandatory, new BigDecimal(gap), List.of(courses));
    }

    @Test
    void ordersMandatoryFirstThenGapDescThenCode() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();
        PathPlan plan = PathPlanner.plan(List.of(
                skill(a, "A", false, "50", course("C-A", SkillLevel.BASIC)),
                skill(b, "B", true, "10", course("C-B", SkillLevel.BASIC)),
                skill(c, "C", true, "30", course("C-C", SkillLevel.BASIC)),
                skill(d, "D", true, "30", course("C-D", SkillLevel.BASIC))));

        assertThat(plan.steps()).extracting(PlannedStep::skillId).containsExactly(c, d, b, a);
    }

    @Test
    void gapTieUsesCompareToNotEquals() {
        UUID z = UUID.randomUUID();
        UUID a = UUID.randomUUID();
        PathPlan plan = PathPlanner.plan(List.of(
                skill(z, "Z", true, "30.0", course("C-Z", SkillLevel.BASIC)),
                skill(a, "A", true, "30.00", course("C-A", SkillLevel.BASIC))));

        assertThat(plan.steps()).extracting(PlannedStep::skillId).containsExactly(a, z);
    }

    @Test
    void takesAtMostTwoCoursesLowestLevelFirst() {
        UUID s = UUID.randomUUID();
        PathPlan plan = PathPlanner.plan(List.of(
                skill(s, "S", true, "20",
                        course("LMS-B", SkillLevel.FAIR),
                        course("LMS-C", SkillLevel.BASIC),
                        course("LMS-A", SkillLevel.BASIC))));

        assertThat(plan.steps()).extracting(PlannedStep::lmsCourseId).containsExactly("LMS-A", "LMS-C");
        assertThat(plan.uncovered()).isEmpty();
    }

    @Test
    void skipsCourseAlreadyUsedByHigherPrioritySkill() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        PathPlan plan = PathPlanner.plan(List.of(
                skill(first, "A", true, "50", course("SHARED", SkillLevel.BASIC)),
                skill(second, "B", true, "40", course("SHARED", SkillLevel.BASIC)),
                skill(third, "C", true, "30",
                        course("SHARED", SkillLevel.BASIC), course("OWN", SkillLevel.FAIR))));

        assertThat(plan.steps()).extracting(PlannedStep::lmsCourseId).containsExactly("SHARED", "OWN");
        assertThat(plan.steps().get(1).skillId()).isEqualTo(third);
        assertThat(plan.uncovered()).hasSize(1);
        assertThat(plan.uncovered().get(0).skillId()).isEqualTo(second);
        assertThat(plan.uncovered().get(0).reason()).isEqualTo(UncoveredReason.SHARED_COURSE);
    }

    @Test
    void skillWithoutCoursesIsNoCourse() {
        UUID s = UUID.randomUUID();
        PathPlan plan = PathPlanner.plan(List.of(skill(s, "S", true, "20")));

        assertThat(plan.steps()).isEmpty();
        assertThat(plan.uncovered()).hasSize(1);
        assertThat(plan.uncovered().get(0).skillId()).isEqualTo(s);
        assertThat(plan.uncovered().get(0).reason()).isEqualTo(UncoveredReason.NO_COURSE);
    }

    @Test
    void stepOrdersAreSequentialFromOne() {
        PathPlan plan = PathPlanner.plan(List.of(
                skill(UUID.randomUUID(), "A", true, "50",
                        course("C1", SkillLevel.BASIC), course("C2", SkillLevel.FAIR)),
                skill(UUID.randomUUID(), "B", false, "20", course("C3", SkillLevel.BASIC))));

        assertThat(plan.steps()).extracting(PlannedStep::order).containsExactly(1, 2, 3);
    }

    @Test
    void copiesMandatoryFlagToSteps() {
        PathPlan plan = PathPlanner.plan(List.of(
                skill(UUID.randomUUID(), "A", true, "10", course("C1", SkillLevel.BASIC)),
                skill(UUID.randomUUID(), "B", false, "60", course("C2", SkillLevel.BASIC))));

        assertThat(plan.steps()).extracting(PlannedStep::mandatory).containsExactly(true, false);
    }

    @Test
    void emptyInputGivesEmptyPlan() {
        PathPlan plan = PathPlanner.plan(List.of());

        assertThat(plan.steps()).isEmpty();
        assertThat(plan.uncovered()).isEmpty();
    }
}
