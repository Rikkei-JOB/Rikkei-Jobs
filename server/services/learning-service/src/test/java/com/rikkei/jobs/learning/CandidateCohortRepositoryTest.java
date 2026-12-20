package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.entity.CandidateCohort;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.repository.CandidateCohortRepository;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Kiểm tra entity và repository bản sao cohort trên H2; {@code @AfterEach} xoá đúng dữ liệu test tạo. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class CandidateCohortRepositoryTest {

    @Autowired CandidateCohortRepository cohortRepository;
    @Autowired EnrollmentRepository enrollmentRepository;

    private final List<UUID> cohortUserIds = new ArrayList<>();
    private final List<UUID> enrollmentIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        cohortRepository.deleteAllById(cohortUserIds);
        enrollmentRepository.deleteAllById(enrollmentIds);
    }

    @Test
    void updateReturnsZeroWhenMissing() {
        int updated =
                cohortRepository.updateCohort(UUID.randomUUID(), "A", "L1", "K1", Instant.now());

        assertThat(updated).isZero();
    }

    @Test
    void updateReturnsOneAndChangesValues() {
        UUID userId = UUID.randomUUID();
        saveCohort(userId);
        Instant newTime = Instant.parse("2026-12-01T00:00:00Z");

        int updated = cohortRepository.updateCohort(userId, "Tên mới", "LỚP-2", "Khoá 2", newTime);

        assertThat(updated).isEqualTo(1);
        CandidateCohort c = cohortRepository.findById(userId).orElseThrow();
        assertThat(c.getFullName()).isEqualTo("Tên mới");
        assertThat(c.getClassCode()).isEqualTo("LỚP-2");
        assertThat(c.getCourseName()).isEqualTo("Khoá 2");
        assertThat(c.getSyncedAt()).isEqualTo(newTime);
    }

    @Test
    void findUserIdsWithoutCohortIncludesCompletedSyncedEnrollment() {
        UUID userId = UUID.randomUUID();
        saveEnrollment(userId, EnrollmentStatus.COMPLETED, Instant.now());

        assertThat(cohortRepository.findUserIdsWithoutCohort()).contains(userId);
    }

    @Test
    void findUserIdsWithoutCohortExcludesUsersWithCohort() {
        UUID userId = UUID.randomUUID();
        saveEnrollment(userId, EnrollmentStatus.COMPLETED, Instant.now());
        saveCohort(userId);

        assertThat(cohortRepository.findUserIdsWithoutCohort()).doesNotContain(userId);
    }

    @Test
    void findUserIdsWithoutCohortIsDistinct() {
        UUID userId = UUID.randomUUID();
        saveEnrollment(userId, EnrollmentStatus.COMPLETED, Instant.now());
        saveEnrollment(userId, EnrollmentStatus.COMPLETED, null);

        assertThat(cohortRepository.findUserIdsWithoutCohort()).filteredOn(userId::equals).hasSize(1);
    }

    private void saveCohort(UUID userId) {
        CandidateCohort c = new CandidateCohort();
        c.setUserId(userId);
        c.setFullName("Nguyễn Văn A");
        c.setClassCode("LOP-1");
        c.setCourseName("Khoá 1");
        c.setSyncedAt(Instant.now());
        cohortRepository.saveAndFlush(c);
        cohortUserIds.add(userId);
    }

    private void saveEnrollment(UUID userId, EnrollmentStatus status, Instant evidenceSyncedAt) {
        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setLmsCourseId("TEST-" + UUID.randomUUID());
        e.setSkillId(UUID.randomUUID());
        e.setStatus(status);
        e.setProgress(100);
        e.setEnrolledAt(Instant.now());
        e.setCompletedAt(Instant.now());
        e.setEvidenceSyncedAt(evidenceSyncedAt);
        enrollmentIds.add(enrollmentRepository.saveAndFlush(e).getId());
    }
}
