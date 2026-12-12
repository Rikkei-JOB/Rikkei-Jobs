package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Kiểm tra các ràng buộc DB của migration V3 ({@code skill_course_mappings} và {@code enrollments}).
 *
 * <p>JdbcTemplate không dùng default_schema của Hibernate nên tên bảng phải kèm tiền tố
 * {@code learning.}. Mỗi dòng dùng UUID ngẫu nhiên và mã khoá học {@code TEST-<UUID>};
 * {@code @AfterEach} chỉ xoá đúng những dòng test này tạo để không đụng dữ liệu seed V4.
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class CourseSchemaTest {

    @Autowired JdbcTemplate jdbc;

    // Theo dõi đúng các dòng do test tạo để dọn dẹp sau mỗi test, không ảnh hưởng seed V4.
    private final List<UUID> enrollmentIds = new ArrayList<>();
    private final List<UUID> mappingIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (UUID id : enrollmentIds) {
            jdbc.update("DELETE FROM learning.enrollments WHERE id = ?", id);
        }
        for (UUID id : mappingIds) {
            jdbc.update("DELETE FROM learning.skill_course_mappings WHERE id = ?", id);
        }
    }

    // --- skill_course_mappings ---

    @ParameterizedTest
    @CsvSource({
        "BASIC,BASIC,true",
        "BASIC,EXCELLENT,true",
        "FAIR,EXCELLENT,true",
        "FAIR,GOOD,true",
        "GOOD,FAIR,false",
        "EXCELLENT,BASIC,false",
        "GOOD,BASIC,false"
    })
    void mappingEnforcesSkillLevelOrder(String levelFrom, String levelTo, boolean hopLe) {
        UUID id = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        String courseId = newTestCourseId();

        if (hopLe) {
            assertThatCode(
                            () ->
                                    insertMapping(
                                            id,
                                            skillId,
                                            courseId,
                                            "Khoá học kiểm thử",
                                            "Gợi ý bài học",
                                            levelFrom,
                                            levelTo))
                    .doesNotThrowAnyException();
            assertThat(countMappingById(id)).isEqualTo(1);
        } else {
            assertThatThrownBy(
                            () ->
                                    insertMapping(
                                            id,
                                            skillId,
                                            courseId,
                                            "Khoá học kiểm thử",
                                            "Gợi ý bài học",
                                            levelFrom,
                                            levelTo))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Test
    void mappingRejectsUnknownLevelFrom() {
        assertThatThrownBy(
                        () ->
                                insertMapping(
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        newTestCourseId(),
                                        "Khoá học kiểm thử",
                                        "Gợi ý bài học",
                                        "MASTER",
                                        "EXCELLENT"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void mappingRejectsUnknownLevelTo() {
        assertThatThrownBy(
                        () ->
                                insertMapping(
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        newTestCourseId(),
                                        "Khoá học kiểm thử",
                                        "Gợi ý bài học",
                                        "BASIC",
                                        "MASTER"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void mappingRejectsDuplicateSkillAndCourse() {
        UUID skillId = UUID.randomUUID();
        String courseId = newTestCourseId();

        insertMapping(
                UUID.randomUUID(),
                skillId,
                courseId,
                "Khoá học 1",
                "Gợi ý 1",
                "BASIC",
                "FAIR");

        assertThatThrownBy(
                        () ->
                                insertMapping(
                                        UUID.randomUUID(),
                                        skillId,
                                        courseId,
                                        "Khoá học 2",
                                        "Gợi ý 2",
                                        "FAIR",
                                        "GOOD"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void mappingAcceptsSameCourseWithDifferentSkill() {
        String courseId = newTestCourseId();
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();

        assertThatCode(
                        () -> {
                            insertMapping(
                                    firstId,
                                    UUID.randomUUID(),
                                    courseId,
                                    "Khoá học dùng chung",
                                    "Gợi ý kỹ năng 1",
                                    "BASIC",
                                    "GOOD");
                            insertMapping(
                                    secondId,
                                    UUID.randomUUID(),
                                    courseId,
                                    "Khoá học dùng chung",
                                    "Gợi ý kỹ năng 2",
                                    "BASIC",
                                    "GOOD");
                        })
                .doesNotThrowAnyException();

        assertThat(countMappingById(firstId)).isEqualTo(1);
        assertThat(countMappingById(secondId)).isEqualTo(1);
    }

    @Test
    void mappingRejectsNullLessonHint() {
        assertThatThrownBy(
                        () ->
                                insertMapping(
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        newTestCourseId(),
                                        "Khoá học kiểm thử",
                                        null,
                                        "BASIC",
                                        "FAIR"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void mappingRejectsNullCourseName() {
        assertThatThrownBy(
                        () ->
                                insertMapping(
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        newTestCourseId(),
                                        null,
                                        "Gợi ý bài học",
                                        "BASIC",
                                        "FAIR"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // --- enrollments ---

    @ParameterizedTest
    @CsvSource({
        "ENROLLED,true",
        "IN_PROGRESS,true",
        "COMPLETED,true",
        "DONE,false"
    })
    void enrollmentValidatesStatus(String status, boolean hopLe) {
        UUID id = UUID.randomUUID();
        if (hopLe) {
            assertThatCode(
                            () ->
                                    insertEnrollment(
                                            id,
                                            UUID.randomUUID(),
                                            newTestCourseId(),
                                            UUID.randomUUID(),
                                            status,
                                            0,
                                            null,
                                            OffsetDateTime.now(),
                                            null,
                                            null))
                    .doesNotThrowAnyException();
            assertThat(countEnrollmentById(id)).isEqualTo(1);
        } else {
            assertThatThrownBy(
                            () ->
                                    insertEnrollment(
                                            id,
                                            UUID.randomUUID(),
                                            newTestCourseId(),
                                            UUID.randomUUID(),
                                            status,
                                            0,
                                            null,
                                            OffsetDateTime.now(),
                                            null,
                                            null))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @ParameterizedTest
    @CsvSource({
        "0,true",
        "100,true",
        "-1,false",
        "101,false"
    })
    void enrollmentValidatesProgressRange(int progress, boolean hopLe) {
        UUID id = UUID.randomUUID();
        if (hopLe) {
            assertThatCode(
                            () ->
                                    insertEnrollment(
                                            id,
                                            UUID.randomUUID(),
                                            newTestCourseId(),
                                            UUID.randomUUID(),
                                            "IN_PROGRESS",
                                            progress,
                                            null,
                                            OffsetDateTime.now(),
                                            null,
                                            null))
                    .doesNotThrowAnyException();
            assertThat(countEnrollmentById(id)).isEqualTo(1);
        } else {
            assertThatThrownBy(
                            () ->
                                    insertEnrollment(
                                            id,
                                            UUID.randomUUID(),
                                            newTestCourseId(),
                                            UUID.randomUUID(),
                                            "IN_PROGRESS",
                                            progress,
                                            null,
                                            OffsetDateTime.now(),
                                            null,
                                            null))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "NULL,true",
                "0,true",
                "0.00,true",
                "100,true",
                "100.00,true",
                "85.50,true",
                "-0.01,false",
                "100.01,false"
            },
            nullValues = "NULL")
    void enrollmentValidatesScoreRange(BigDecimal score, boolean hopLe) {
        UUID id = UUID.randomUUID();
        if (hopLe) {
            assertThatCode(
                            () ->
                                    insertEnrollment(
                                            id,
                                            UUID.randomUUID(),
                                            newTestCourseId(),
                                            UUID.randomUUID(),
                                            "COMPLETED",
                                            100,
                                            score,
                                            OffsetDateTime.now(),
                                            OffsetDateTime.now(),
                                            null))
                    .doesNotThrowAnyException();
            assertThat(countEnrollmentById(id)).isEqualTo(1);
        } else {
            assertThatThrownBy(
                            () ->
                                    insertEnrollment(
                                            id,
                                            UUID.randomUUID(),
                                            newTestCourseId(),
                                            UUID.randomUUID(),
                                            "COMPLETED",
                                            100,
                                            score,
                                            OffsetDateTime.now(),
                                            OffsetDateTime.now(),
                                            null))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Test
    void enrollmentRejectsDuplicateUserAndCourseEvenWhenSkillDiffers() {
        UUID userId = UUID.randomUUID();
        String courseId = newTestCourseId();

        insertEnrollment(
                UUID.randomUUID(),
                userId,
                courseId,
                UUID.randomUUID(),
                "ENROLLED",
                0,
                null,
                OffsetDateTime.now(),
                null,
                null);

        assertThatThrownBy(
                        () ->
                                insertEnrollment(
                                        UUID.randomUUID(),
                                        userId,
                                        courseId,
                                        UUID.randomUUID(),
                                        "ENROLLED",
                                        0,
                                        null,
                                        OffsetDateTime.now(),
                                        null,
                                        null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void enrollmentAcceptsSameUserWithDifferentCourse() {
        UUID userId = UUID.randomUUID();
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();

        assertThatCode(
                        () -> {
                            insertEnrollment(
                                    firstId,
                                    userId,
                                    newTestCourseId(),
                                    UUID.randomUUID(),
                                    "ENROLLED",
                                    0,
                                    null,
                                    OffsetDateTime.now(),
                                    null,
                                    null);
                            insertEnrollment(
                                    secondId,
                                    userId,
                                    newTestCourseId(),
                                    UUID.randomUUID(),
                                    "ENROLLED",
                                    0,
                                    null,
                                    OffsetDateTime.now(),
                                    null,
                                    null);
                        })
                .doesNotThrowAnyException();

        assertThat(countEnrollmentById(firstId)).isEqualTo(1);
        assertThat(countEnrollmentById(secondId)).isEqualTo(1);
    }

    @Test
    void enrollmentAcceptsDifferentUserWithSameCourse() {
        String courseId = newTestCourseId();
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();

        assertThatCode(
                        () -> {
                            insertEnrollment(
                                    firstId,
                                    UUID.randomUUID(),
                                    courseId,
                                    UUID.randomUUID(),
                                    "ENROLLED",
                                    0,
                                    null,
                                    OffsetDateTime.now(),
                                    null,
                                    null);
                            insertEnrollment(
                                    secondId,
                                    UUID.randomUUID(),
                                    courseId,
                                    UUID.randomUUID(),
                                    "ENROLLED",
                                    0,
                                    null,
                                    OffsetDateTime.now(),
                                    null,
                                    null);
                        })
                .doesNotThrowAnyException();

        assertThat(countEnrollmentById(firstId)).isEqualTo(1);
        assertThat(countEnrollmentById(secondId)).isEqualTo(1);
    }

    @Test
    void enrollmentAllowsNullCompletedAtAndEvidenceSyncedAt() {
        UUID id = UUID.randomUUID();
        assertThatCode(
                        () ->
                                insertEnrollment(
                                        id,
                                        UUID.randomUUID(),
                                        newTestCourseId(),
                                        UUID.randomUUID(),
                                        "ENROLLED",
                                        0,
                                        null,
                                        OffsetDateTime.now(),
                                        null,
                                        null))
                .doesNotThrowAnyException();
        assertThat(countEnrollmentById(id)).isEqualTo(1);
    }

    @Test
    void enrollmentRejectsNullEnrolledAt() {
        assertThatThrownBy(
                        () ->
                                insertEnrollment(
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        newTestCourseId(),
                                        UUID.randomUUID(),
                                        "ENROLLED",
                                        0,
                                        null,
                                        null,
                                        null,
                                        null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void enrollmentDefaultsProgressToZeroWhenColumnOmitted() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO learning.enrollments (id, user_id, lms_course_id, skill_id, status, enrolled_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?)",
                id,
                UUID.randomUUID(),
                newTestCourseId(),
                UUID.randomUUID(),
                "ENROLLED",
                OffsetDateTime.now());
        enrollmentIds.add(id);

        Integer progress =
                jdbc.queryForObject(
                        "SELECT progress FROM learning.enrollments WHERE id = ?",
                        Integer.class,
                        id);
        assertThat(progress).isZero();
    }

    // --- helpers: ghi lại id sau khi insert thành công (insert lỗi sẽ ném trước khi ghi) ---

    private String newTestCourseId() {
        return "TEST-" + UUID.randomUUID();
    }

    private void insertMapping(
            UUID id,
            UUID skillId,
            String lmsCourseId,
            String courseName,
            String lessonHint,
            String levelFrom,
            String levelTo) {
        jdbc.update(
                "INSERT INTO learning.skill_course_mappings"
                        + " (id, skill_id, lms_course_id, course_name, lesson_hint, level_from, level_to)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                id,
                skillId,
                lmsCourseId,
                courseName,
                lessonHint,
                levelFrom,
                levelTo);
        mappingIds.add(id);
    }

    private void insertEnrollment(
            UUID id,
            UUID userId,
            String lmsCourseId,
            UUID skillId,
            String status,
            int progress,
            BigDecimal score,
            OffsetDateTime enrolledAt,
            OffsetDateTime completedAt,
            OffsetDateTime evidenceSyncedAt) {
        jdbc.update(
                "INSERT INTO learning.enrollments"
                        + " (id, user_id, lms_course_id, skill_id, status, progress, score, enrolled_at, completed_at, evidence_synced_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id,
                userId,
                lmsCourseId,
                skillId,
                status,
                progress,
                score,
                enrolledAt,
                completedAt,
                evidenceSyncedAt);
        enrollmentIds.add(id);
    }

    private int countMappingById(UUID id) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM learning.skill_course_mappings WHERE id = ?",
                Integer.class,
                id);
    }

    private int countEnrollmentById(UUID id) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM learning.enrollments WHERE id = ?", Integer.class, id);
    }
}
