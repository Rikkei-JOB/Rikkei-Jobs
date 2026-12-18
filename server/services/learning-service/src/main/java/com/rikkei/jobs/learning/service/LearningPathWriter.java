package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.util.PathPlanner;
import com.rikkei.jobs.learning.util.StepStatusRule;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ghi nguyên tử một lộ trình học cùng các bước của nó trong một transaction.
 *
 * <p>Không gọi HTTP trong bean này; nơi gọi phải có sẵn kế hoạch và ghi danh. Cần gọi từ bean khác
 * để proxy {@code @Transactional} có tác dụng. {@code DataIntegrityViolationException} do khoá
 * duy nhất {@code active_user_id} được để lan ra và transaction rollback toàn bộ.
 */
// @Repository (một dạng @Component) để Spring dịch lỗi JPA thô từ EntityManager sang DataIntegrityViolationException.
@Repository
@RequiredArgsConstructor
public class LearningPathWriter {

    private final EntityManager entityManager;

    /** Tạo lộ trình ACTIVE và các bước; trạng thái bước suy ra từ ghi danh theo mã khoá học. */
    @Transactional
    public CreatedPath create(UUID userId, TargetType type, UUID targetId, int readinessAtStart,
            List<PathPlanner.PlannedStep> steps, Map<String, Enrollment> enrollmentsByCourse) {
        return doCreate(userId, type, targetId, readinessAtStart, steps, enrollmentsByCourse, false, null);
    }

    /**
     * Như {@link #create(UUID, TargetType, UUID, int, List, Map)} nhưng chỉ lưu trữ đúng lộ trình ACTIVE mà
     * nơi gọi đã thấy ({@code expectedActivePathId}, null nếu lúc đó chưa có). Nếu lúc ghi lộ trình ACTIVE
     * đã khác (yêu cầu đồng thời vừa thay nó) thì ném 409 {@code LEARNING_PATH_ACTIVE} thay vì lưu trữ nhầm
     * lộ trình mới tạo.
     */
    @Transactional
    public CreatedPath create(UUID userId, TargetType type, UUID targetId, int readinessAtStart,
            List<PathPlanner.PlannedStep> steps, Map<String, Enrollment> enrollmentsByCourse,
            UUID expectedActivePathId) {
        return doCreate(userId, type, targetId, readinessAtStart, steps, enrollmentsByCourse, true,
                expectedActivePathId);
    }

    private CreatedPath doCreate(UUID userId, TargetType type, UUID targetId, int readinessAtStart,
            List<PathPlanner.PlannedStep> steps, Map<String, Enrollment> enrollmentsByCourse,
            boolean checkExpected, UUID expectedActivePathId) {
        Instant now = Instant.now();

        archiveCompletedActivePath(userId, now, checkExpected, expectedActivePathId);

        LearningPath path = new LearningPath();
        path.setUserId(userId);
        path.setTargetType(type);
        path.setTargetId(targetId);
        path.setReadinessAtStart(readinessAtStart);
        path.setStatus(LearningPathStatus.ACTIVE);
        path.setActiveUserId(userId);
        path.setArchivedAt(null);
        path.setCreatedAt(now);
        entityManager.persist(path);
        entityManager.flush();

        // LearningPathStep dùng @IdClass không cài Persistable nên phải persist để ép INSERT.
        List<LearningPathStep> created = new ArrayList<>();
        for (PathPlanner.PlannedStep planned : steps) {
            Enrollment enrollment = enrollmentsByCourse.get(planned.lmsCourseId());
            StepStatus status = StepStatusRule.initialStatus(enrollment);

            LearningPathStep step = new LearningPathStep();
            step.setPathId(path.getId());
            step.setStepOrder(planned.order());
            step.setSkillId(planned.skillId());
            step.setLmsCourseId(planned.lmsCourseId());
            step.setMandatory(planned.mandatory());
            step.setStatus(status);
            step.setDoneAt(status == StepStatus.DONE ? StepStatusRule.doneAt(enrollment, now) : null);
            entityManager.persist(step);
            created.add(step);
        }
        entityManager.flush();
        return new CreatedPath(path, created);
    }

    /**
     * Lưu trữ lộ trình ACTIVE của chính {@code userId} nếu mọi bước đã DONE (cùng transaction với việc tạo mới).
     * Lộ trình còn bước chưa xong được để nguyên để khoá duy nhất {@code active_user_id} chặn lộ trình mới.
     */
    private void archiveCompletedActivePath(UUID userId, Instant now, boolean checkExpected,
            UUID expectedActivePathId) {
        List<LearningPath> active = entityManager
                .createQuery("select p from LearningPath p where p.userId = :userId and p.status = :status",
                        LearningPath.class)
                .setParameter("userId", userId)
                .setParameter("status", LearningPathStatus.ACTIVE)
                .getResultList();
        if (checkExpected) {
            for (LearningPath current : active) {
                if (!current.getId().equals(expectedActivePathId)) {
                    throw new LearningException(LearningErrorCode.LEARNING_PATH_ACTIVE);
                }
            }
        }
        for (LearningPath old : active) {
            List<LearningPathStep> oldSteps = entityManager
                    .createQuery("select s from LearningPathStep s where s.pathId = :pathId", LearningPathStep.class)
                    .setParameter("pathId", old.getId())
                    .getResultList();
            if (oldSteps.stream().allMatch(s -> s.getStatus() == StepStatus.DONE)) {
                old.setStatus(LearningPathStatus.ARCHIVED);
                old.setArchivedAt(now);
                old.setActiveUserId(null);
                entityManager.flush();
            }
        }
    }

    /** Lộ trình vừa tạo cùng các bước của nó. */
    public record CreatedPath(LearningPath path, List<LearningPathStep> steps) {}
}
