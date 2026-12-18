package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.LearningPathRepository;
import com.rikkei.jobs.learning.repository.LearningPathStepRepository;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

/** Kiểm tra ghi nguyên tử lộ trình và các bước; mỗi test dùng userId ngẫu nhiên và dọn theo userId. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class LearningPathWriterTest {

    @Autowired LearningPathWriter writer;
    @Autowired LearningPathRepository paths;
    @Autowired LearningPathStepRepository steps;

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
        createdUserIds.clear();
    }

    @Test
    void statusesFollowEnrollments() {
        UUID userId = newUserId();
        Instant completedAt = Instant.parse("2026-12-01T08:00:00Z");
        List<PlannedStep> planned = List.of(
                step(1, "C-DONE"), step(2, "C-DOING"), step(3, "C-NONE"));
        Map<String, Enrollment> enrollments = Map.of(
                "C-DONE", enrollment(EnrollmentStatus.COMPLETED, completedAt),
                "C-DOING", enrollment(EnrollmentStatus.IN_PROGRESS, null));

        var created = writer.create(userId, TargetType.POSITION, UUID.randomUUID(), 40, planned, enrollments);

        LearningPath path = created.path();
        assertThat(path.getId()).isNotNull();
        assertThat(path.getStatus()).isEqualTo(LearningPathStatus.ACTIVE);
        assertThat(path.getActiveUserId()).isEqualTo(userId);
        assertThat(path.getArchivedAt()).isNull();
        assertThat(path.getReadinessAtStart()).isEqualTo(40);

        List<LearningPathStep> saved = steps.findByPathIdOrderByStepOrder(path.getId());
        assertThat(saved).hasSize(3);
        assertThat(saved.get(0).getStatus()).isEqualTo(StepStatus.DONE);
        assertThat(saved.get(0).getDoneAt()).isEqualTo(completedAt);
        assertThat(saved.get(1).getStatus()).isEqualTo(StepStatus.DOING);
        assertThat(saved.get(1).getDoneAt()).isNull();
        assertThat(saved.get(2).getStatus()).isEqualTo(StepStatus.TODO);
        assertThat(saved.get(2).getDoneAt()).isNull();
        assertThat(created.steps()).hasSize(3);
    }

    @Test
    void completedWithNullCompletedAtStillGetsDoneAt() {
        UUID userId = newUserId();
        Instant before = Instant.now();

        var created = writer.create(userId, TargetType.JOB, UUID.randomUUID(), 10,
                List.of(step(1, "C1")),
                Map.of("C1", enrollment(EnrollmentStatus.COMPLETED, null)));

        LearningPathStep saved = steps.findByPathIdOrderByStepOrder(created.path().getId()).get(0);
        assertThat(saved.getStatus()).isEqualTo(StepStatus.DONE);
        assertThat(saved.getDoneAt()).isNotNull().isAfterOrEqualTo(before.minusSeconds(1));
    }

    @Test
    void secondCreateForSameUserThrowsAndKeepsFirst() {
        UUID userId = newUserId();
        var first = writer.create(userId, TargetType.POSITION, UUID.randomUUID(), 20,
                List.of(step(1, "C1"), step(2, "C2")), Map.of());

        assertThatThrownBy(() -> writer.create(userId, TargetType.JOB, UUID.randomUUID(), 30,
                List.of(step(1, "C3")), Map.of()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(steps.findByPathIdOrderByStepOrder(first.path().getId())).hasSize(2);
        assertThat(paths.findAll().stream().filter(p -> userId.equals(p.getUserId()))).hasSize(1);
    }

    @Test
    void twoUsersMayEachHaveActivePath() {
        UUID u1 = newUserId();
        UUID u2 = newUserId();
        UUID targetId = UUID.randomUUID();

        var a = writer.create(u1, TargetType.POSITION, targetId, 10, List.of(step(1, "C1")), Map.of());
        var b = writer.create(u2, TargetType.POSITION, targetId, 10, List.of(step(1, "C1")), Map.of());

        assertThat(a.path().getId()).isNotEqualTo(b.path().getId());
        assertThat(paths.existsByUserIdAndStatus(u1, LearningPathStatus.ACTIVE)).isTrue();
        assertThat(paths.existsByUserIdAndStatus(u2, LearningPathStatus.ACTIVE)).isTrue();
    }

    @Test
    void createArchivesCompletedActivePathInSameTransaction() {
        UUID userId = newUserId();
        var old = writer.create(userId, TargetType.POSITION, UUID.randomUUID(), 10,
                List.of(step(1, "C1")), Map.of("C1", enrollment(EnrollmentStatus.COMPLETED, null)));

        var fresh = writer.create(userId, TargetType.JOB, UUID.randomUUID(), 20,
                List.of(step(1, "C2")), Map.of());

        LearningPath archived = paths.findById(old.path().getId()).orElseThrow();
        assertThat(archived.getStatus()).isEqualTo(LearningPathStatus.ARCHIVED);
        assertThat(archived.getArchivedAt()).isNotNull();
        assertThat(archived.getActiveUserId()).isNull();
        LearningPath active = paths.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE).orElseThrow();
        assertThat(active.getId()).isEqualTo(fresh.path().getId());
        assertThat(steps.findByPathIdOrderByStepOrder(old.path().getId())).hasSize(1);
    }

    @Test
    void createWithStaleExpectedActivePathIsRejectedAndKeepsNewerPath() {
        UUID userId = newUserId();
        var current = writer.create(userId, TargetType.POSITION, UUID.randomUUID(), 10,
                List.of(step(1, "C1")), Map.of("C1", enrollment(EnrollmentStatus.COMPLETED, null)));

        // Yêu cầu đến sau chỉ thấy lộ trình đã bị thay (id cũ) nên không được lưu trữ lộ trình hiện tại.
        assertThatThrownBy(() -> writer.create(userId, TargetType.JOB, UUID.randomUUID(), 20,
                List.of(step(1, "C2")), Map.of(), UUID.randomUUID()))
                .isInstanceOf(LearningException.class);

        LearningPath still = paths.findById(current.path().getId()).orElseThrow();
        assertThat(still.getStatus()).isEqualTo(LearningPathStatus.ACTIVE);
        assertThat(still.getArchivedAt()).isNull();
        assertThat(paths.findAll().stream().filter(p -> userId.equals(p.getUserId()))).hasSize(1);
    }

    @Test
    void createWithMatchingExpectedActivePathArchivesIt() {
        UUID userId = newUserId();
        var old = writer.create(userId, TargetType.POSITION, UUID.randomUUID(), 10,
                List.of(step(1, "C1")), Map.of("C1", enrollment(EnrollmentStatus.COMPLETED, null)));

        var fresh = writer.create(userId, TargetType.JOB, UUID.randomUUID(), 20,
                List.of(step(1, "C2")), Map.of(), old.path().getId());

        assertThat(paths.findById(old.path().getId()).orElseThrow().getStatus())
                .isEqualTo(LearningPathStatus.ARCHIVED);
        assertThat(paths.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE).orElseThrow().getId())
                .isEqualTo(fresh.path().getId());
    }

    @Test
    void createLeavesIncompleteActivePathAndFailsOnUniqueKey() {
        UUID userId = newUserId();
        var old = writer.create(userId, TargetType.POSITION, UUID.randomUUID(), 10,
                List.of(step(1, "C1"), step(2, "C2")),
                Map.of("C1", enrollment(EnrollmentStatus.COMPLETED, null)));

        assertThatThrownBy(() -> writer.create(userId, TargetType.JOB, UUID.randomUUID(), 20,
                List.of(step(1, "C3")), Map.of()))
                .isInstanceOf(DataIntegrityViolationException.class);

        LearningPath still = paths.findById(old.path().getId()).orElseThrow();
        assertThat(still.getStatus()).isEqualTo(LearningPathStatus.ACTIVE);
        assertThat(still.getActiveUserId()).isEqualTo(userId);
        assertThat(still.getArchivedAt()).isNull();
    }

    @Test
    void failedInsertRollsBackArchiving() {
        UUID userId = newUserId();
        var old = writer.create(userId, TargetType.POSITION, UUID.randomUUID(), 10,
                List.of(step(1, "C1")), Map.of("C1", enrollment(EnrollmentStatus.COMPLETED, null)));

        // Hai bước trùng step_order làm lỗi khi ghi bước, sau khi lộ trình cũ đã được lưu trữ và flush.
        assertThatThrownBy(() -> writer.create(userId, TargetType.JOB, UUID.randomUUID(), 20,
                List.of(step(1, "C2"), step(1, "C3")), Map.of()))
                .isInstanceOf(RuntimeException.class);

        LearningPath still = paths.findById(old.path().getId()).orElseThrow();
        assertThat(still.getStatus()).isEqualTo(LearningPathStatus.ACTIVE);
        assertThat(still.getActiveUserId()).isEqualTo(userId);
        assertThat(still.getArchivedAt()).isNull();
        assertThat(paths.findAll().stream().filter(p -> userId.equals(p.getUserId()))).hasSize(1);
    }

    private UUID newUserId() {
        UUID id = UUID.randomUUID();
        createdUserIds.add(id);
        return id;
    }

    private static PlannedStep step(int order, String courseId) {
        return new PlannedStep(order, UUID.randomUUID(), courseId, true);
    }

    private static Enrollment enrollment(EnrollmentStatus status, Instant completedAt) {
        Enrollment e = new Enrollment();
        e.setStatus(status);
        e.setCompletedAt(completedAt);
        return e;
    }
}
