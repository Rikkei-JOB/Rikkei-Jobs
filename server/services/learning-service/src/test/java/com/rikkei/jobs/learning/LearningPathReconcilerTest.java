package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.LearningPathRepository;
import com.rikkei.jobs.learning.repository.LearningPathStepRepository;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import com.rikkei.jobs.learning.service.LearningPathWriter;
import com.rikkei.jobs.learning.util.PathPlanner.PlannedStep;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Kiểm tra đối chiếu trạng thái bước lộ trình với ghi danh; mỗi test dùng userId ngẫu nhiên và dọn theo userId. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class LearningPathReconcilerTest {

    @Autowired LearningPathReconciler reconciler;
    @Autowired LearningPathWriter writer;
    @Autowired LearningPathRepository paths;
    @Autowired LearningPathStepRepository steps;
    @Autowired EnrollmentRepository enrollments;
    @Autowired JdbcTemplate jdbc;

    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        List<LearningPath> own = paths.findAll().stream()
                .filter(p -> createdUserIds.contains(p.getUserId()))
                .toList();
        for (LearningPath p : own) {
            steps.deleteAll(steps.findByPathIdOrderByStepOrder(p.getId()));
        }
        paths.deleteAll(own);
        enrollments.deleteAll(enrollments.findAll().stream()
                .filter(e -> createdUserIds.contains(e.getUserId()))
                .toList());
        createdUserIds.clear();
    }

    @Test
    void completedEnrollmentMakesStepDone() {
        UUID userId = newUserId();
        Instant completedAt = Instant.parse("2026-12-01T08:00:00Z");
        LearningPath path = newPath(userId, "C1");
        saveEnrollment(userId, "C1", EnrollmentStatus.COMPLETED, completedAt);

        reconciler.reconcile(userId);

        LearningPathStep s = onlyStep(path);
        assertThat(s.getStatus()).isEqualTo(StepStatus.DONE);
        assertThat(s.getDoneAt()).isEqualTo(completedAt);
    }

    @Test
    void completedWithNullCompletedAtUsesNow() {
        UUID userId = newUserId();
        LearningPath path = newPath(userId, "C1");
        saveEnrollment(userId, "C1", EnrollmentStatus.COMPLETED, null);
        Instant before = Instant.now();

        reconciler.reconcile(userId);

        LearningPathStep s = onlyStep(path);
        assertThat(s.getStatus()).isEqualTo(StepStatus.DONE);
        assertThat(s.getDoneAt()).isNotNull().isAfterOrEqualTo(before.minusSeconds(1));
    }

    @Test
    void inProgressMakesStepDoing() {
        UUID userId = newUserId();
        LearningPath path = newPath(userId, "C1");
        saveEnrollment(userId, "C1", EnrollmentStatus.IN_PROGRESS, null);

        reconciler.reconcile(userId);

        LearningPathStep s = onlyStep(path);
        assertThat(s.getStatus()).isEqualTo(StepStatus.DOING);
        assertThat(s.getDoneAt()).isNull();
    }

    @Test
    void noEnrollmentKeepsTodo() {
        UUID userId = newUserId();
        LearningPath path = newPath(userId, "C1");

        reconciler.reconcile(userId);

        assertThat(onlyStep(path).getStatus()).isEqualTo(StepStatus.TODO);
    }

    @Test
    void doingFallsBackToTodoWhenEnrollmentMissing() {
        UUID userId = newUserId();
        Enrollment seed = enrollment(userId, "C1", EnrollmentStatus.IN_PROGRESS, null);
        LearningPath path = writer.create(userId, TargetType.POSITION, UUID.randomUUID(), 10,
                List.of(step(1, "C1")), Map.of("C1", seed)).path();
        assertThat(onlyStep(path).getStatus()).isEqualTo(StepStatus.DOING);

        reconciler.reconcile(userId);

        LearningPathStep s = onlyStep(path);
        assertThat(s.getStatus()).isEqualTo(StepStatus.TODO);
        assertThat(s.getDoneAt()).isNull();
    }

    @Test
    void doneNeverRegresses() {
        UUID userId = newUserId();
        Instant completedAt = Instant.parse("2026-12-01T08:00:00Z");
        Enrollment seed = enrollment(userId, "C1", EnrollmentStatus.COMPLETED, completedAt);
        LearningPath path = writer.create(userId, TargetType.POSITION, UUID.randomUUID(), 10,
                List.of(step(1, "C1"), step(2, "C2")), Map.of("C1", seed)).path();
        // C1: ghi danh bị đồng bộ lùi về IN_PROGRESS; C2: không còn ghi danh nào.
        saveEnrollment(userId, "C1", EnrollmentStatus.IN_PROGRESS, null);

        reconciler.reconcile(userId);

        List<LearningPathStep> saved = steps.findByPathIdOrderByStepOrder(path.getId());
        assertThat(saved.get(0).getStatus()).isEqualTo(StepStatus.DONE);
        assertThat(saved.get(0).getDoneAt()).isEqualTo(completedAt);
        assertThat(saved.get(1).getStatus()).isEqualTo(StepStatus.TODO);
    }

    @Test
    void secondCallKeepsDoneAt() {
        UUID userId = newUserId();
        LearningPath path = newPath(userId, "C1");
        saveEnrollment(userId, "C1", EnrollmentStatus.COMPLETED, null);

        reconciler.reconcile(userId);
        Instant first = onlyStep(path).getDoneAt();
        reconciler.reconcile(userId);

        LearningPathStep s = onlyStep(path);
        assertThat(s.getStatus()).isEqualTo(StepStatus.DONE);
        assertThat(s.getDoneAt()).isEqualTo(first);
    }

    @Test
    void noActivePathIsNoop() {
        UUID userId = newUserId();
        saveEnrollment(userId, "C1", EnrollmentStatus.COMPLETED, null);

        reconciler.reconcile(userId);

        assertThat(paths.findAll().stream().filter(p -> userId.equals(p.getUserId()))).isEmpty();
    }

    @Test
    void archivedPathIsIgnored() {
        UUID userId = newUserId();
        UUID pathId = UUID.randomUUID();
        jdbc.update("INSERT INTO learning.learning_paths (id, user_id, target_type, target_id, "
                        + "readiness_at_start, status, created_at, archived_at, active_user_id) "
                        + "VALUES (?, ?, 'POSITION', ?, 10, 'ARCHIVED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL)",
                pathId, userId, UUID.randomUUID());
        LearningPathStep s = new LearningPathStep();
        s.setPathId(pathId);
        s.setStepOrder(1);
        s.setSkillId(UUID.randomUUID());
        s.setLmsCourseId("C1");
        s.setMandatory(true);
        s.setStatus(StepStatus.TODO);
        steps.save(s);
        saveEnrollment(userId, "C1", EnrollmentStatus.COMPLETED, null);

        reconciler.reconcile(userId);

        assertThat(steps.findByPathIdOrderByStepOrder(pathId).get(0).getStatus()).isEqualTo(StepStatus.TODO);
    }

    @Test
    void ignoresOtherUsersEnrollments() {
        UUID userId = newUserId();
        UUID other = newUserId();
        LearningPath path = newPath(userId, "C1");
        saveEnrollment(other, "C1", EnrollmentStatus.COMPLETED, null);

        reconciler.reconcile(userId);

        assertThat(onlyStep(path).getStatus()).isEqualTo(StepStatus.TODO);
    }

    private LearningPath newPath(UUID userId, String courseId) {
        return writer.create(userId, TargetType.POSITION, UUID.randomUUID(), 10,
                List.of(step(1, courseId)), Map.of()).path();
    }

    private LearningPathStep onlyStep(LearningPath path) {
        return steps.findByPathIdOrderByStepOrder(path.getId()).get(0);
    }

    private UUID newUserId() {
        UUID id = UUID.randomUUID();
        createdUserIds.add(id);
        return id;
    }

    private static PlannedStep step(int order, String courseId) {
        return new PlannedStep(order, UUID.randomUUID(), courseId, true);
    }

    private static Enrollment enrollment(UUID userId, String courseId, EnrollmentStatus status, Instant completedAt) {
        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setLmsCourseId(courseId);
        e.setSkillId(UUID.randomUUID());
        e.setStatus(status);
        e.setProgress(status == EnrollmentStatus.COMPLETED ? 100 : 40);
        e.setEnrolledAt(Instant.now());
        e.setCompletedAt(completedAt);
        return e;
    }

    private void saveEnrollment(UUID userId, String courseId, EnrollmentStatus status, Instant completedAt) {
        enrollments.save(enrollment(userId, courseId, status, completedAt));
    }
}
