package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.LearningPathRepository;
import com.rikkei.jobs.learning.repository.LearningPathStepRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Kiểm tra entity và repository của lộ trình học trên H2.
 *
 * <p>Bước được ghi bằng {@code EntityManager.persist} (khoá ghép không dùng được {@code saveAll}).
 * {@code @AfterEach} xoá đúng các lộ trình do test tạo (bước xoá theo cascade).
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class LearningPathRepositoryTest {

    @Autowired LearningPathRepository pathRepository;
    @Autowired LearningPathStepRepository stepRepository;
    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;

    private final List<UUID> pathIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (UUID id : pathIds) {
            pathRepository.deleteById(id);
        }
    }

    @Test
    void persistsPathAndStepsAndReadsStepsInOrder() {
        UUID userId = UUID.randomUUID();
        LearningPath path = newPath(userId, LearningPathStatus.ACTIVE);
        UUID pathId = path.getId();

        tx.executeWithoutResult(
                s -> {
                    for (int order : new int[] {3, 1, 2}) {
                        LearningPathStep step = new LearningPathStep();
                        step.setPathId(pathId);
                        step.setStepOrder(order);
                        step.setSkillId(UUID.randomUUID());
                        step.setLmsCourseId("TEST-" + UUID.randomUUID());
                        step.setMandatory(order == 1);
                        step.setStatus(StepStatus.TODO);
                        em.persist(step);
                    }
                });

        List<LearningPathStep> steps = stepRepository.findByPathIdOrderByStepOrder(pathId);
        assertThat(steps).extracting(LearningPathStep::getStepOrder).containsExactly(1, 2, 3);
        assertThat(steps.get(0).isMandatory()).isTrue();
        assertThat(steps.get(0).getStatus()).isEqualTo(StepStatus.TODO);
    }

    @Test
    void existsByUserIdAndStatusIsTrueOnlyForActive() {
        UUID activeUser = UUID.randomUUID();
        UUID archivedUser = UUID.randomUUID();
        newPath(activeUser, LearningPathStatus.ACTIVE);
        newPath(archivedUser, LearningPathStatus.ARCHIVED);

        assertThat(pathRepository.existsByUserIdAndStatus(activeUser, LearningPathStatus.ACTIVE))
                .isTrue();
        assertThat(pathRepository.existsByUserIdAndStatus(archivedUser, LearningPathStatus.ACTIVE))
                .isFalse();
        assertThat(
                        pathRepository.existsByUserIdAndStatus(
                                archivedUser, LearningPathStatus.ARCHIVED))
                .isTrue();
    }

    @Test
    void historyQueryIsNewestArchivedFirstAndCapped() {
        UUID userId = UUID.randomUUID();
        Instant base = Instant.parse("2026-01-01T00:00:00Z");
        for (int i = 0; i < 55; i++) {
            newArchivedPath(userId, base.plusSeconds(i));
        }

        List<LearningPath> history = pathRepository.findTop50ByUserIdAndStatusOrderByArchivedAtDescCreatedAtDesc(
                userId, LearningPathStatus.ARCHIVED);

        assertThat(history).hasSize(50);
        assertThat(history.get(0).getArchivedAt()).isEqualTo(base.plusSeconds(54));
        assertThat(history.get(49).getArchivedAt()).isEqualTo(base.plusSeconds(5));
        assertThat(history).extracting(LearningPath::getArchivedAt).isSortedAccordingTo(
                java.util.Comparator.reverseOrder());
    }

    @Test
    void historyQueryIgnoresOtherUsersAndActive() {
        UUID userId = UUID.randomUUID();
        LearningPath mine = newArchivedPath(userId, Instant.parse("2026-02-01T00:00:00Z"));
        newArchivedPath(UUID.randomUUID(), Instant.parse("2026-02-02T00:00:00Z"));
        newPath(userId, LearningPathStatus.ACTIVE);

        List<LearningPath> history = pathRepository.findTop50ByUserIdAndStatusOrderByArchivedAtDescCreatedAtDesc(
                userId, LearningPathStatus.ARCHIVED);

        assertThat(history).extracting(LearningPath::getId).containsExactly(mine.getId());
    }

    @Test
    void findByPathIdInReturnsStepsOfAllGivenPaths() {
        UUID userId = UUID.randomUUID();
        LearningPath p1 = newArchivedPath(userId, Instant.parse("2026-03-01T00:00:00Z"));
        LearningPath p2 = newArchivedPath(userId, Instant.parse("2026-03-02T00:00:00Z"));
        LearningPath p3 = newArchivedPath(userId, Instant.parse("2026-03-03T00:00:00Z"));
        addStep(p1.getId(), 1);
        addStep(p1.getId(), 2);
        addStep(p2.getId(), 1);
        addStep(p3.getId(), 1);

        List<LearningPathStep> steps = stepRepository.findByPathIdIn(List.of(p1.getId(), p2.getId()));

        assertThat(steps).hasSize(3);
        assertThat(steps).extracting(LearningPathStep::getPathId).containsOnly(p1.getId(), p2.getId());
    }

    private void addStep(UUID pathId, int order) {
        tx.executeWithoutResult(
                s -> {
                    LearningPathStep step = new LearningPathStep();
                    step.setPathId(pathId);
                    step.setStepOrder(order);
                    step.setSkillId(UUID.randomUUID());
                    step.setLmsCourseId("TEST-" + UUID.randomUUID());
                    step.setMandatory(true);
                    step.setStatus(StepStatus.TODO);
                    em.persist(step);
                });
    }

    private LearningPath newArchivedPath(UUID userId, Instant archivedAt) {
        LearningPath p = new LearningPath();
        p.setUserId(userId);
        p.setTargetType(TargetType.POSITION);
        p.setTargetId(UUID.randomUUID());
        p.setReadinessAtStart(50);
        p.setStatus(LearningPathStatus.ARCHIVED);
        p.setCreatedAt(archivedAt.minusSeconds(10));
        p.setArchivedAt(archivedAt);
        p.setActiveUserId(null);
        LearningPath saved = pathRepository.save(p);
        pathIds.add(saved.getId());
        return saved;
    }

    private LearningPath newPath(UUID userId, LearningPathStatus status) {
        LearningPath p = new LearningPath();
        p.setUserId(userId);
        p.setTargetType(TargetType.POSITION);
        p.setTargetId(UUID.randomUUID());
        p.setReadinessAtStart(50);
        p.setStatus(status);
        p.setCreatedAt(Instant.now());
        if (status == LearningPathStatus.ACTIVE) {
            p.setActiveUserId(userId);
        } else {
            p.setArchivedAt(Instant.now());
        }
        LearningPath saved = pathRepository.save(p);
        pathIds.add(saved.getId());
        return saved;
    }
}
