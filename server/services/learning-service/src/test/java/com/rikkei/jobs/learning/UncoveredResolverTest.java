package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.util.GapPriority;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.UncoveredReason;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.entity.SkillLevel;
import com.rikkei.jobs.learning.util.PathPlanner.UncoveredSkill;
import com.rikkei.jobs.learning.util.UncoveredResolver;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UncoveredResolverTest {

    private GapItemResponse missing(UUID id, String code, String current) {
        return new GapItemResponse(new SkillRefResponse(id, code, code), true, 70,
                new BigDecimal(current), new BigDecimal("30"), GapPriority.HIGH);
    }

    private SkillCourseMapping mapping(UUID skillId, String course, SkillLevel from, SkillLevel to) {
        SkillCourseMapping m = new SkillCourseMapping();
        m.setId(UUID.randomUUID());
        m.setSkillId(skillId);
        m.setLmsCourseId(course);
        m.setCourseName(course);
        m.setLessonHint("");
        m.setLevelFrom(from);
        m.setLevelTo(to);
        return m;
    }

    @Test
    void skipsSkillsThatHaveAStep() {
        UUID a = UUID.randomUUID();
        List<UncoveredSkill> out = UncoveredResolver.resolve(
                List.of(missing(a, "A", "10")), Set.of(a), Set.of(), Map.of());
        assertThat(out).isEmpty();
    }

    @Test
    void noMappingIsNoCourse() {
        UUID a = UUID.randomUUID();
        List<UncoveredSkill> out = UncoveredResolver.resolve(
                List.of(missing(a, "A", "10")), Set.of(), Set.of(), Map.of());
        assertThat(out).containsExactly(new UncoveredSkill(a, UncoveredReason.NO_COURSE));
    }

    @Test
    void levelMismatchIsNoCourse() {
        UUID a = UUID.randomUUID();
        // điểm 10 = BASIC, mapping chỉ phủ GOOD..EXCELLENT
        Map<UUID, List<SkillCourseMapping>> maps = Map.of(a,
                List.of(mapping(a, "C1", SkillLevel.GOOD, SkillLevel.EXCELLENT)));
        List<UncoveredSkill> out = UncoveredResolver.resolve(
                List.of(missing(a, "A", "10")), Set.of(), Set.of("C1"), maps);
        assertThat(out).containsExactly(new UncoveredSkill(a, UncoveredReason.NO_COURSE));
    }

    @Test
    void matchingMappingWithCourseInPathIsShared() {
        UUID a = UUID.randomUUID();
        Map<UUID, List<SkillCourseMapping>> maps = Map.of(a,
                List.of(mapping(a, "C1", SkillLevel.BASIC, SkillLevel.FAIR)));
        List<UncoveredSkill> out = UncoveredResolver.resolve(
                List.of(missing(a, "A", "10")), Set.of(), Set.of("C1"), maps);
        assertThat(out).containsExactly(new UncoveredSkill(a, UncoveredReason.SHARED_COURSE));
    }

    @Test
    void matchingMappingWithCourseNotInPathIsNoCourse() {
        UUID a = UUID.randomUUID();
        Map<UUID, List<SkillCourseMapping>> maps = Map.of(a,
                List.of(mapping(a, "C1", SkillLevel.BASIC, SkillLevel.FAIR)));
        List<UncoveredSkill> out = UncoveredResolver.resolve(
                List.of(missing(a, "A", "10")), Set.of(), Set.of("OTHER"), maps);
        assertThat(out).containsExactly(new UncoveredSkill(a, UncoveredReason.NO_COURSE));
    }

    @Test
    void keepsInputOrder() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        Map<UUID, List<SkillCourseMapping>> maps = Map.of(b,
                List.of(mapping(b, "C1", SkillLevel.BASIC, SkillLevel.FAIR)));
        List<UncoveredSkill> out = UncoveredResolver.resolve(
                List.of(missing(c, "C", "10"), missing(a, "A", "10"), missing(b, "B", "10")),
                Set.of(), Set.of("C1"), maps);
        assertThat(out).containsExactly(
                new UncoveredSkill(c, UncoveredReason.NO_COURSE),
                new UncoveredSkill(a, UncoveredReason.NO_COURSE),
                new UncoveredSkill(b, UncoveredReason.SHARED_COURSE));
    }
}
