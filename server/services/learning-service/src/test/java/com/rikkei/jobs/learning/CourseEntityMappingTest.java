package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.entity.SkillLevel;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Kiểm tra ánh xạ entity và các truy vấn của {@link EnrollmentRepository} và
 * {@link SkillCourseMappingRepository} với {@code ddl-auto: validate} trên H2.
 *
 * <p>Mỗi test chỉ xoá đúng các dòng ghi danh do chính nó tạo trong {@code @AfterEach}, không đụng
 * dữ liệu seed.
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class CourseEntityMappingTest {

    private static final UUID SKILL_OOP = UUID.fromString("00000000-0000-0000-0001-000000000013");
    private static final UUID SKILL_SQL = UUID.fromString("00000000-0000-0000-0001-000000000003");
    private static final UUID SKILL_GIT = UUID.fromString("00000000-0000-0000-0001-000000000004");
    private static final UUID SKILL_DOCKER =
            UUID.fromString("00000000-0000-0000-0001-000000000011");

    @Autowired SkillCourseMappingRepository skillCourseMappings;
    @Autowired EnrollmentRepository enrollments;

    private final List<UUID> createdEnrollmentIds = new ArrayList<>();

    @AfterEach
    void cleanUpCreatedEnrollments() {
        if (!createdEnrollmentIds.isEmpty()) {
            enrollments.deleteAllById(createdEnrollmentIds);
            enrollments.flush();
            createdEnrollmentIds.clear();
        }
    }

    @Test
    void saveAndFindByUserIdAndLmsCourseIdReadsBackFields() {
        UUID userId = UUID.randomUUID();
        Instant enrolledAt = Instant.parse("2026-12-11T08:00:00Z");

        saveEnrollment(
                userId,
                "LMS-C-JAVA-02",
                SKILL_OOP,
                EnrollmentStatus.IN_PROGRESS,
                65,
                new BigDecimal("78.50"),
                enrolledAt,
                null,
                null);

        Enrollment found =
                enrollments.findByUserIdAndLmsCourseId(userId, "LMS-C-JAVA-02").orElseThrow();
        assertThat(found.getStatus()).isEqualTo(EnrollmentStatus.IN_PROGRESS);
        assertThat(found.getProgress()).isEqualTo(65);
        assertThat(found.getScore()).isNotNull();
        assertThat(found.getScore().compareTo(new BigDecimal("78.50"))).isZero();
        assertThat(found.getEnrolledAt()).isEqualTo(enrolledAt);
    }

    @Test
    void existsByUserIdAndLmsCourseIdReturnsTrueForOwnerAndFalseForOtherUser() {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();

        saveEnrollment(
                userId,
                "LMS-C-SQL-01",
                SKILL_SQL,
                EnrollmentStatus.ENROLLED,
                0,
                null,
                Instant.parse("2026-12-11T08:10:00Z"),
                null,
                null);

        assertThat(enrollments.existsByUserIdAndLmsCourseId(userId, "LMS-C-SQL-01")).isTrue();
        assertThat(enrollments.existsByUserIdAndLmsCourseId(otherUserId, "LMS-C-SQL-01")).isFalse();
    }

    @Test
    void findByUserIdOrderByEnrolledAtDescReturnsNewestFirst() {
        UUID userId = UUID.randomUUID();
        Instant older = Instant.parse("2026-12-10T09:00:00Z");
        Instant newer = Instant.parse("2026-12-11T10:30:00Z");

        saveEnrollment(
                userId,
                "LMS-C-GIT-01",
                SKILL_GIT,
                EnrollmentStatus.ENROLLED,
                0,
                null,
                older,
                null,
                null);
        saveEnrollment(
                userId,
                "LMS-C-DOCKER-01",
                SKILL_DOCKER,
                EnrollmentStatus.IN_PROGRESS,
                40,
                null,
                newer,
                null,
                null);

        List<Enrollment> results = enrollments.findByUserIdOrderByEnrolledAtDesc(userId);
        assertThat(results)
                .extracting(Enrollment::getLmsCourseId)
                .containsExactly("LMS-C-DOCKER-01", "LMS-C-GIT-01");
    }

    @Test
    void findOpenByUserIdReturnsNotCompletedAndUnsyncedCompletedOnly() {
        UUID userId = UUID.randomUUID();
        Instant base = Instant.parse("2026-12-11T07:00:00Z");

        saveEnrollment(
                userId,
                "LMS-C-GIT-01",
                SKILL_GIT,
                EnrollmentStatus.ENROLLED,
                0,
                null,
                base,
                null,
                null);
        saveEnrollment(
                userId,
                "LMS-C-SQL-01",
                SKILL_SQL,
                EnrollmentStatus.COMPLETED,
                100,
                new BigDecimal("80.00"),
                base.plusSeconds(60),
                base.plusSeconds(3600),
                null);
        saveEnrollment(
                userId,
                "LMS-C-DOCKER-01",
                SKILL_DOCKER,
                EnrollmentStatus.COMPLETED,
                100,
                new BigDecimal("90.00"),
                base.plusSeconds(120),
                base.plusSeconds(3600),
                base.plusSeconds(3700));

        List<Enrollment> open = enrollments.findOpenByUserId(userId);
        assertThat(open)
                .extracting(Enrollment::getLmsCourseId)
                .containsExactlyInAnyOrder("LMS-C-GIT-01", "LMS-C-SQL-01");
    }

    @Test
    void findUserIdsWithOpenEnrollmentsContainsOpenUsersAndExcludesSyncedOnlyUser() {
        UUID userWithOpen = UUID.randomUUID();
        UUID userWithUnsyncedCompleted = UUID.randomUUID();
        UUID userWithSyncedOnly = UUID.randomUUID();
        Instant base = Instant.parse("2026-12-11T07:00:00Z");

        // Một người có hai ghi danh mở nhưng chỉ xuất hiện một lần (distinct).
        saveEnrollment(
                userWithOpen,
                "LMS-C-GIT-01",
                SKILL_GIT,
                EnrollmentStatus.ENROLLED,
                0,
                null,
                base,
                null,
                null);
        saveEnrollment(
                userWithOpen,
                "LMS-C-SQL-01",
                SKILL_SQL,
                EnrollmentStatus.IN_PROGRESS,
                50,
                null,
                base.plusSeconds(60),
                null,
                null);

        saveEnrollment(
                userWithUnsyncedCompleted,
                "LMS-C-DOCKER-01",
                SKILL_DOCKER,
                EnrollmentStatus.COMPLETED,
                100,
                new BigDecimal("85.00"),
                base,
                base.plusSeconds(1800),
                null);

        saveEnrollment(
                userWithSyncedOnly,
                "LMS-C-JAVA-02",
                SKILL_OOP,
                EnrollmentStatus.COMPLETED,
                100,
                new BigDecimal("88.00"),
                base,
                base.plusSeconds(1800),
                base.plusSeconds(1900));

        List<UUID> openUserIds = enrollments.findUserIdsWithOpenEnrollments();
        assertThat(openUserIds).contains(userWithOpen, userWithUnsyncedCompleted);
        assertThat(openUserIds).doesNotContain(userWithSyncedOnly);
        assertThat(openUserIds.stream().filter(userWithOpen::equals).count()).isEqualTo(1);
    }

    @Test
    void skillCourseMappingQueriesReadSeededOopMapping() {
        List<SkillCourseMapping> bySkill = skillCourseMappings.findBySkillIdIn(List.of(SKILL_OOP));
        assertThat(bySkill).hasSize(1);
        assertThat(bySkill.getFirst().getLmsCourseId()).isEqualTo("LMS-C-JAVA-02");

        SkillCourseMapping mapping =
                skillCourseMappings
                        .findByLmsCourseIdAndSkillId("LMS-C-JAVA-02", SKILL_OOP)
                        .orElseThrow();
        assertThat(mapping.getLevelFrom()).isEqualTo(SkillLevel.BASIC);
        assertThat(mapping.getLevelTo()).isEqualTo(SkillLevel.GOOD);
    }

    private Enrollment saveEnrollment(
            UUID userId,
            String lmsCourseId,
            UUID skillId,
            EnrollmentStatus status,
            int progress,
            BigDecimal score,
            Instant enrolledAt,
            Instant completedAt,
            Instant evidenceSyncedAt) {
        Enrollment enrollment = new Enrollment();
        enrollment.setUserId(userId);
        enrollment.setLmsCourseId(lmsCourseId);
        enrollment.setSkillId(skillId);
        enrollment.setStatus(status);
        enrollment.setProgress(progress);
        enrollment.setScore(score);
        enrollment.setEnrolledAt(enrolledAt);
        enrollment.setCompletedAt(completedAt);
        enrollment.setEvidenceSyncedAt(evidenceSyncedAt);

        Enrollment saved = enrollments.saveAndFlush(enrollment);
        createdEnrollmentIds.add(saved.getId());
        return saved;
    }
}
