package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.dto.response.LearningPathHistoryItemResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import com.rikkei.jobs.learning.dto.response.RadarSkillResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.dto.response.UncoveredReason;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.mapper.CourseSuggestionMapper;
import com.rikkei.jobs.learning.mapper.LearningPathMapper;
import com.rikkei.jobs.learning.util.PathPlanner;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LearningPathMapperTest {

    private final LearningPathMapper mapper = new LearningPathMapper(new CourseSuggestionMapper());

    private final UUID skillA = UUID.randomUUID();
    private final UUID skillB = UUID.randomUUID();
    private final UUID skillC = UUID.randomUUID();
    private final Map<UUID, SkillRefResponse> skills = Map.of(
            skillA, new SkillRefResponse(skillA, "JAVA", "Java"),
            skillB, new SkillRefResponse(skillB, "SQL", "SQL"),
            skillC, new SkillRefResponse(skillC, "GIT", "Git"));
    private final TargetResponse target = new TargetResponse(TargetType.POSITION, UUID.randomUUID(), "Backend");

    private LearningPath path() {
        LearningPath p = new LearningPath();
        p.setId(UUID.randomUUID());
        p.setStatus(LearningPathStatus.ACTIVE);
        p.setReadinessAtStart(40);
        p.setCreatedAt(Instant.parse("2026-12-18T00:00:00Z"));
        return p;
    }

    private LearningPathStep step(int order, UUID skillId, String course, StepStatus status) {
        LearningPathStep s = new LearningPathStep();
        s.setStepOrder(order);
        s.setSkillId(skillId);
        s.setLmsCourseId(course);
        s.setMandatory(true);
        s.setStatus(status);
        return s;
    }

    private SkillCourseMapping mapping(UUID skillId, String course, String name, String hint) {
        SkillCourseMapping m = new SkillCourseMapping();
        m.setSkillId(skillId);
        m.setLmsCourseId(course);
        m.setCourseName(name);
        m.setLessonHint(hint);
        return m;
    }

    private LearningPathResponse build(
            List<LearningPathStep> steps,
            Integer current,
            List<SkillCourseMapping> mappings,
            Map<String, Enrollment> enrollments,
            List<PathPlanner.UncoveredSkill> uncovered) {
        return mapper.toResponse(path(), steps, target, current, skills, mappings, enrollments, uncovered);
    }

    @Test
    void computesProgressDoneTotalPercent() {
        LearningPathResponse r = build(
                List.of(step(1, skillA, "C1", StepStatus.DONE),
                        step(2, skillB, "C2", StepStatus.DOING),
                        step(3, skillC, "C3", StepStatus.TODO)),
                null, List.of(), Map.of(), List.of());
        assertThat(r.progress().done()).isEqualTo(1);
        assertThat(r.progress().total()).isEqualTo(3);
        assertThat(r.progress().percent()).isEqualTo(33);
        assertThat(r.steps()).extracting(s -> s.order()).containsExactly(1, 2, 3);
        assertThat(r.steps().get(0).skill().code()).isEqualTo("JAVA");
    }

    @Test
    void usesMappingNameAndHintAndFallsBackToCourseId() {
        LearningPathResponse r = build(
                List.of(step(1, skillA, "C1", StepStatus.TODO), step(2, skillB, "C2", StepStatus.TODO)),
                null, List.of(mapping(skillA, "C1", "Java cơ bản", "Học bài 1")), Map.of(), List.of());
        assertThat(r.steps().get(0).course().name()).isEqualTo("Java cơ bản");
        assertThat(r.steps().get(0).course().lessonHint()).isEqualTo("Học bài 1");
        assertThat(r.steps().get(1).course().name()).isEqualTo("C2");
        assertThat(r.steps().get(1).course().lessonHint()).isNull();
    }

    @Test
    void enrollmentNullWhenNotEnrolled() {
        Enrollment e = new Enrollment();
        e.setSkillId(skillA);
        e.setStatus(EnrollmentStatus.IN_PROGRESS);
        LearningPathResponse r = build(
                List.of(step(1, skillA, "C1", StepStatus.DOING), step(2, skillB, "C2", StepStatus.TODO)),
                null, List.of(), Map.of("C1", e), List.of());
        assertThat(r.steps().get(0).enrollment()).isNotNull();
        assertThat(r.steps().get(0).enrollment().status()).isEqualTo(EnrollmentStatus.IN_PROGRESS);
        assertThat(r.steps().get(1).enrollment()).isNull();
    }

    @Test
    void mapsUncoveredWithSkillRef() {
        LearningPathResponse r = build(
                List.of(), null, List.of(), Map.of(),
                List.of(new PathPlanner.UncoveredSkill(skillC, UncoveredReason.NO_COURSE)));
        assertThat(r.uncovered()).hasSize(1);
        assertThat(r.uncovered().get(0).skill().code()).isEqualTo("GIT");
        assertThat(r.uncovered().get(0).reason()).isEqualTo(UncoveredReason.NO_COURSE);
        assertThat(r.progress().percent()).isZero();
    }

    @Test
    void copiesReadinessAtStartAndCurrent() {
        LearningPathResponse r = build(List.of(), 55, List.of(), Map.of(), List.of());
        assertThat(r.readiness().atStart()).isEqualTo(40);
        assertThat(r.readiness().current()).isEqualTo(55);
        assertThat(r.target()).isEqualTo(target);
        assertThat(r.status()).isEqualTo(LearningPathStatus.ACTIVE);
    }

    @Test
    void detailResponsePassesRadarAndSynced() {
        List<RadarSkillResponse> radar =
                List.of(new RadarSkillResponse(skills.get(skillA), new BigDecimal("70.5"), 80));
        LearningPathResponse r = mapper.toDetailResponse(
                path(), List.of(step(1, skillA, "C1", StepStatus.TODO)), target, 55, skills,
                List.of(), Map.of(), List.of(), radar, true);
        assertThat(r.radar()).isEqualTo(radar);
        assertThat(r.synced()).isTrue();
        assertThat(r.readiness().current()).isEqualTo(55);
    }

    @Test
    void detailResponseKeepsNullRadarAndCurrent() {
        LearningPathResponse r = mapper.toDetailResponse(
                path(), List.of(step(1, skillA, "C1", StepStatus.TODO), step(2, skillB, "C2", StepStatus.TODO)),
                target, null, skills, List.of(), Map.of(), List.of(), null, null);
        assertThat(r.radar()).isNull();
        assertThat(r.synced()).isNull();
        assertThat(r.readiness().current()).isNull();
        assertThat(r.steps()).hasSize(2);
    }

    @Test
    void historyItemMapsFieldsAndPercent() {
        LearningPath p = path();
        p.setStatus(LearningPathStatus.ARCHIVED);
        p.setArchivedAt(Instant.parse("2026-12-19T00:00:00Z"));
        LearningPathHistoryItemResponse r = mapper.toHistoryItem(p, target, 2, 3);
        assertThat(r.id()).isEqualTo(p.getId());
        assertThat(r.target()).isEqualTo(target);
        assertThat(r.createdAt()).isEqualTo(p.getCreatedAt());
        assertThat(r.archivedAt()).isEqualTo(Instant.parse("2026-12-19T00:00:00Z"));
        assertThat(r.readinessAtStart()).isEqualTo(40);
        assertThat(r.progress().done()).isEqualTo(2);
        assertThat(r.progress().total()).isEqualTo(3);
        assertThat(r.progress().percent()).isEqualTo(67);
    }

    @Test
    void historyItemWithZeroTotalHasZeroPercent() {
        LearningPathHistoryItemResponse r = mapper.toHistoryItem(path(), target, 0, 0);
        assertThat(r.progress().percent()).isZero();
    }

    @Test
    void historyItemKeepsNullTargetName() {
        TargetResponse noName = new TargetResponse(TargetType.JOB, UUID.randomUUID(), null);
        LearningPathHistoryItemResponse r = mapper.toHistoryItem(path(), noName, 1, 2);
        assertThat(r.target().name()).isNull();
        assertThat(r.target().type()).isEqualTo(TargetType.JOB);
    }
}
