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
