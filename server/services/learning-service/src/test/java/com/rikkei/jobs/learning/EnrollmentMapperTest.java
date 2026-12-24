package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.dto.response.EnrollmentResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.mapper.EnrollmentMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EnrollmentMapperTest {

    private final EnrollmentMapper mapper = new EnrollmentMapper();

    @Test
    void toResponseMapsNewEnrollmentWithUnsyncedEvidence() {
        UUID id = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        Instant enrolledAt = Instant.parse("2026-12-10T08:00:00Z");

        Enrollment enrollment = new Enrollment();
        enrollment.setId(id);
        enrollment.setUserId(UUID.randomUUID());
        enrollment.setLmsCourseId("LMS-C-JAVA-01");
        enrollment.setSkillId(skillId);
        enrollment.setStatus(EnrollmentStatus.ENROLLED);
        enrollment.setProgress(0);
        enrollment.setScore(null);
        enrollment.setEnrolledAt(enrolledAt);
        enrollment.setCompletedAt(null);
        enrollment.setEvidenceSyncedAt(null);

        EnrollmentResponse response = mapper.toResponse(enrollment, "Java cơ bản");

        assertThat(response.id()).isEqualTo(id);
        assertThat(response.lmsCourseId()).isEqualTo("LMS-C-JAVA-01");
        assertThat(response.courseName()).isEqualTo("Java cơ bản");
        assertThat(response.skillId()).isEqualTo(skillId);
        assertThat(response.status()).isEqualTo(EnrollmentStatus.ENROLLED);
        assertThat(response.progress()).isZero();
        assertThat(response.score()).isNull();
        assertThat(response.enrolledAt()).isEqualTo(enrolledAt);
        assertThat(response.completedAt()).isNull();
        assertThat(response.evidenceSynced()).isFalse();
    }

    @Test
    void toResponseMapsCompletedEnrollmentWithSyncedEvidenceAndScore() {
        UUID id = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        Instant enrolledAt = Instant.parse("2026-11-01T08:00:00Z");
        Instant completedAt = Instant.parse("2026-12-01T10:30:00Z");
        Instant evidenceSyncedAt = Instant.parse("2026-12-01T10:31:00Z");

        Enrollment enrollment = new Enrollment();
        enrollment.setId(id);
        enrollment.setUserId(UUID.randomUUID());
        enrollment.setLmsCourseId("LMS-C-SQL-01");
        enrollment.setSkillId(skillId);
        enrollment.setStatus(EnrollmentStatus.COMPLETED);
        enrollment.setProgress(100);
        enrollment.setScore(new BigDecimal("80.00"));
        enrollment.setEnrolledAt(enrolledAt);
        enrollment.setCompletedAt(completedAt);
        enrollment.setEvidenceSyncedAt(evidenceSyncedAt);

        EnrollmentResponse response = mapper.toResponse(enrollment, "SQL nâng cao");

        assertThat(response.id()).isEqualTo(id);
        assertThat(response.lmsCourseId()).isEqualTo("LMS-C-SQL-01");
        assertThat(response.courseName()).isEqualTo("SQL nâng cao");
        assertThat(response.skillId()).isEqualTo(skillId);
        assertThat(response.status()).isEqualTo(EnrollmentStatus.COMPLETED);
        assertThat(response.progress()).isEqualTo(100);
        assertThat(response.score()).isEqualByComparingTo("80.00");
        assertThat(response.enrolledAt()).isEqualTo(enrolledAt);
        assertThat(response.completedAt()).isEqualTo(completedAt);
        assertThat(response.evidenceSynced()).isTrue();
    }
}
