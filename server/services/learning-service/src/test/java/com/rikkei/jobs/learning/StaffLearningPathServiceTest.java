package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.entity.TargetPosition;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.mapper.CourseSuggestionMapper;
import com.rikkei.jobs.learning.mapper.GapAnalysisMapper;
import com.rikkei.jobs.learning.mapper.LearningPathMapper;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.LearningPathRepository;
import com.rikkei.jobs.learning.repository.LearningPathStepRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.repository.TargetPositionRepository;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.GapRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.TargetRow;
import com.rikkei.jobs.learning.service.impl.StaffLearningPathServiceImpl;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StaffLearningPathServiceTest {

    @Mock LearningPathRepository learningPathRepository;
    @Mock LearningPathStepRepository stepRepository;
    @Mock EnrollmentRepository enrollmentRepository;
    @Mock SkillCourseMappingRepository skillCourseMappingRepository;
    @Mock TargetPositionRepository targetPositionRepository;
    @Mock UpskillingQueryRepository upskillingQueryRepository;
    @Mock SkillCatalogClient catalogClient;

    StaffLearningPathServiceImpl service;

    final UUID userId = UUID.randomUUID();
    final UUID pathId = UUID.randomUUID();
    final UUID positionId = UUID.randomUUID();
    final UUID skillA = UUID.randomUUID();
    final UUID skillB = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new StaffLearningPathServiceImpl(learningPathRepository, stepRepository, enrollmentRepository,
                skillCourseMappingRepository, targetPositionRepository, upskillingQueryRepository, catalogClient,
                new GapAnalysisMapper(), new LearningPathMapper(new CourseSuggestionMapper()));
        lenient().when(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId)).thenReturn(List.of());
        lenient().when(skillCourseMappingRepository.findBySkillIdIn(org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of());
        lenient().when(catalogClient.catalog()).thenReturn(Map.of(
                skillA, new CatalogSkill(skillA, "JAVA", "Java"),
                skillB, new CatalogSkill(skillB, "SQL", "SQL")));
        lenient().when(targetPositionRepository.findById(positionId))
                .thenReturn(Optional.of(new TargetPosition(positionId, "DEV", "Java Dev", null)));
        lenient().when(upskillingQueryRepository.targetsByUser(List.of(userId))).thenReturn(Map.of());
        lenient().when(upskillingQueryRepository.gapsByUser(List.of(userId))).thenReturn(Map.of());
    }

    private LearningPath activePath(TargetType type, UUID targetId) {
        LearningPath p = new LearningPath();
        p.setId(pathId);
        p.setUserId(userId);
        p.setTargetType(type);
        p.setTargetId(targetId);
        p.setReadinessAtStart(40);
        p.setStatus(LearningPathStatus.ACTIVE);
        p.setCreatedAt(Instant.parse("2026-12-01T00:00:00Z"));
        when(learningPathRepository.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE))
                .thenReturn(Optional.of(p));
        return p;
    }

    private LearningPathStep step(int order, UUID skill, String course, StepStatus status) {
        LearningPathStep s = new LearningPathStep();
        s.setPathId(pathId);
        s.setStepOrder(order);
        s.setSkillId(skill);
        s.setLmsCourseId(course);
        s.setMandatory(true);
        s.setStatus(status);
        return s;
    }

    private Enrollment enrollment(String course, int progress, Instant enrolledAt) {
        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setLmsCourseId(course);
        e.setSkillId(skillA);
        e.setStatus(EnrollmentStatus.IN_PROGRESS);
        e.setProgress(progress);
        e.setEnrolledAt(enrolledAt);
        return e;
    }

    private void twoSteps() {
        when(stepRepository.findByPathIdOrderByStepOrder(pathId)).thenReturn(List.of(
                step(1, skillA, "C1", StepStatus.DONE), step(2, skillB, "C2", StepStatus.TODO)));
    }

    @Test
    void returnsActivePathWithStepsAndProgress() {
        activePath(TargetType.POSITION, positionId);
        twoSteps();
        when(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId))
                .thenReturn(List.of(enrollment("C2", 30, Instant.parse("2026-12-05T00:00:00Z"))));

        LearningPathResponse r = service.get(userId);

        assertThat(r.id()).isEqualTo(pathId);
        assertThat(r.status()).isEqualTo(LearningPathStatus.ACTIVE);
        assertThat(r.target().name()).isEqualTo("Java Dev");
        assertThat(r.steps()).hasSize(2);
        assertThat(r.steps().get(0).skill().name()).isEqualTo("Java");
        assertThat(r.progress().done()).isEqualTo(1);
        assertThat(r.progress().total()).isEqualTo(2);
        assertThat(r.uncovered()).isEmpty();
        assertThat(r.radar()).isNull();
        assertThat(r.synced()).isNull();
    }

    @Test
    void throwsNotFoundWhenNoActivePath() {
        // Chỉ có lộ trình ARCHIVED: truy vấn ACTIVE trả rỗng nên cũng 404.
        when(learningPathRepository.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(userId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Ứng viên chưa có lộ trình học");
    }

    @Test
    void readinessCurrentFromSnapshotWhenTargetMatches() {
        activePath(TargetType.POSITION, positionId);
        twoSteps();
        when(upskillingQueryRepository.targetsByUser(List.of(userId))).thenReturn(Map.of(
                userId, new TargetRow(userId, TargetType.POSITION, positionId, "Java Dev")));
        when(upskillingQueryRepository.gapsByUser(List.of(userId))).thenReturn(Map.of(userId, List.of(
                new GapRow(userId, skillA, BigDecimal.ZERO),
                new GapRow(userId, skillB, BigDecimal.ONE),
                new GapRow(userId, UUID.randomUUID(), BigDecimal.ZERO))));

        // 2 trên 3 dòng đạt -> 67
        assertThat(service.get(userId).readiness().current()).isEqualTo(67);
    }

    @Test
    void readinessCurrentNullWhenNoSnapshot() {
        activePath(TargetType.POSITION, positionId);
        twoSteps();
        when(upskillingQueryRepository.targetsByUser(List.of(userId))).thenReturn(Map.of(
                userId, new TargetRow(userId, TargetType.POSITION, positionId, "Java Dev")));

        assertThat(service.get(userId).readiness().current()).isNull();
    }

    @Test
    void readinessCurrentNullWhenCandidateTargetDiffersFromPath() {
        activePath(TargetType.POSITION, positionId);
        twoSteps();
        when(upskillingQueryRepository.targetsByUser(List.of(userId))).thenReturn(Map.of(
                userId, new TargetRow(userId, TargetType.POSITION, UUID.randomUUID(), "Khác")));
        lenient().when(upskillingQueryRepository.gapsByUser(List.of(userId))).thenReturn(Map.of(userId, List.of(
                new GapRow(userId, skillA, BigDecimal.ZERO))));

        assertThat(service.get(userId).readiness().current()).isNull();
    }

    @Test
    void catalogFailureFallsBackToSkillIds() {
        activePath(TargetType.POSITION, positionId);
        twoSteps();
        when(catalogClient.catalog()).thenThrow(new RuntimeException("catalog lỗi"));

        LearningPathResponse r = service.get(userId);

        assertThat(r.steps().get(0).skill().name()).isEqualTo(skillA.toString());
        assertThat(r.steps().get(0).skill().code()).isEqualTo(skillA.toString());
    }

    @Test
    void usesEnrollmentOfNewestPerCourse() {
        activePath(TargetType.JOB, UUID.randomUUID());
        twoSteps();
        // Danh sách đã sắp mới nhất trước: bản 80 mới hơn bản 10.
        when(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId)).thenReturn(List.of(
                enrollment("C2", 80, Instant.parse("2026-12-10T00:00:00Z")),
                enrollment("C2", 10, Instant.parse("2026-12-01T00:00:00Z"))));

        LearningPathResponse r = service.get(userId);

        assertThat(r.target().name()).isNull();
        assertThat(r.steps().get(1).enrollment().progress()).isEqualTo(80);
    }

    @Test
    void doesNotDependOnWritingOrExternalClients() {
        Set<String> forbidden = Set.of("LearningPathReconciler", "EnrollmentRefreshService", "LmsCourseClient",
                "LmsIdentityClient", "ProfileSkillClient", "ProfileEvidenceClient", "GapAnalysisService",
                "LearningPathWriter");
        for (Field f : StaffLearningPathServiceImpl.class.getDeclaredFields()) {
            assertThat(forbidden).doesNotContain(f.getType().getSimpleName());
        }
        assertThat(StaffLearningPathServiceImpl.class.isAnnotationPresent(
                org.springframework.transaction.annotation.Transactional.class)).isFalse();
    }
}
