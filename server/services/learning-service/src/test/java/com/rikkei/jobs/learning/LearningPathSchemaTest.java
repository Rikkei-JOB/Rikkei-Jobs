package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Kiểm tra các ràng buộc DB của migration V5 ({@code learning_paths} và {@code learning_path_steps}).
 *
 * <p>JdbcTemplate không dùng default_schema của Hibernate nên tên bảng phải kèm tiền tố
 * {@code learning.}. Mỗi dòng dùng UUID ngẫu nhiên; {@code @AfterEach} chỉ xoá đúng các lộ trình
 * do test tạo (bước xoá theo cascade).
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class LearningPathSchemaTest {

    @Autowired JdbcTemplate jdbc;

    private final List<UUID> pathIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (UUID id : pathIds) {
            jdbc.update("DELETE FROM learning.learning_path_steps WHERE path_id = ?", id);
            jdbc.update("DELETE FROM learning.learning_paths WHERE id = ?", id);
        }
    }

    @Test
    void activePathInsertsAndSecondActiveForSameUserIsRejected() {
        UUID userId = UUID.randomUUID();
        assertThatCode(() -> insertActivePath(UUID.randomUUID(), userId))
                .doesNotThrowAnyException();

        assertThatThrownBy(() -> insertActivePath(UUID.randomUUID(), userId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void archivedPathsMayRepeatForSameUser() {
        UUID userId = UUID.randomUUID();
        assertThatCode(
                        () -> {
                            insertArchivedPath(UUID.randomUUID(), userId, OffsetDateTime.now());
                            insertArchivedPath(UUID.randomUUID(), userId, OffsetDateTime.now());
                            insertActivePath(UUID.randomUUID(), userId);
                        })
                .doesNotThrowAnyException();
        Integer count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM learning.learning_paths WHERE user_id = ?",
                        Integer.class,
                        userId);
        assertThat(count).isEqualTo(3);
    }

    @Test
    void archivedWithoutArchivedAtIsRejected() {
        assertThatThrownBy(() -> insertArchivedPath(UUID.randomUUID(), UUID.randomUUID(), null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void doneStepWithoutDoneAtIsRejected() {
        UUID pathId = UUID.randomUUID();
        insertActivePath(pathId, UUID.randomUUID());

        assertThatThrownBy(() -> insertStep(pathId, 1, "TEST-" + UUID.randomUUID(), "DONE", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void todoStepWithDoneAtIsRejected() {
        UUID pathId = UUID.randomUUID();
        insertActivePath(pathId, UUID.randomUUID());

        assertThatThrownBy(
                        () ->
                                insertStep(
                                        pathId,
                                        1,
                                        "TEST-" + UUID.randomUUID(),
                                        "TODO",
                                        OffsetDateTime.now()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void duplicateCourseInSamePathIsRejected() {
        UUID pathId = UUID.randomUUID();
        insertActivePath(pathId, UUID.randomUUID());
        String courseId = "TEST-" + UUID.randomUUID();
        insertStep(pathId, 1, courseId, "TODO", null);

        assertThatThrownBy(() -> insertStep(pathId, 2, courseId, "TODO", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void stepOrderZeroIsRejected() {
        UUID pathId = UUID.randomUUID();
        insertActivePath(pathId, UUID.randomUUID());

        assertThatThrownBy(() -> insertStep(pathId, 0, "TEST-" + UUID.randomUUID(), "TODO", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingPathCascadesToSteps() {
        UUID pathId = UUID.randomUUID();
        insertActivePath(pathId, UUID.randomUUID());
        insertStep(pathId, 1, "TEST-" + UUID.randomUUID(), "TODO", null);
        insertStep(pathId, 2, "TEST-" + UUID.randomUUID(), "DONE", OffsetDateTime.now());

        jdbc.update("DELETE FROM learning.learning_paths WHERE id = ?", pathId);

        Integer remaining =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM learning.learning_path_steps WHERE path_id = ?",
                        Integer.class,
                        pathId);
        assertThat(remaining).isZero();
    }

    @Test
    void invalidTargetTypeIsRejected() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO learning.learning_paths (id, user_id, target_type, target_id,"
                                                + " readiness_at_start, status, created_at, archived_at, active_user_id)"
                                                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                                        id,
                                        userId,
                                        "COMPANY",
                                        UUID.randomUUID(),
                                        50,
                                        "ACTIVE",
                                        OffsetDateTime.now(),
                                        null,
                                        userId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // --- helpers: ghi lại id sau khi insert thành công để dọn dẹp ---

    private void insertActivePath(UUID id, UUID userId) {
        insertPath(id, userId, "ACTIVE", null, userId);
    }

    private void insertArchivedPath(UUID id, UUID userId, OffsetDateTime archivedAt) {
        insertPath(id, userId, "ARCHIVED", archivedAt, null);
    }

    private void insertPath(
            UUID id, UUID userId, String status, OffsetDateTime archivedAt, UUID activeUserId) {
        jdbc.update(
                "INSERT INTO learning.learning_paths (id, user_id, target_type, target_id,"
                        + " readiness_at_start, status, created_at, archived_at, active_user_id)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id,
                userId,
                "POSITION",
                UUID.randomUUID(),
                50,
                status,
                OffsetDateTime.now(),
                archivedAt,
                activeUserId);
        pathIds.add(id);
    }

    private void insertStep(
            UUID pathId, int order, String courseId, String status, OffsetDateTime doneAt) {
        jdbc.update(
                "INSERT INTO learning.learning_path_steps (path_id, step_order, skill_id,"
                        + " lms_course_id, mandatory, status, done_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                pathId,
                order,
                UUID.randomUUID(),
                courseId,
                true,
                status,
                doneAt);
    }
}
