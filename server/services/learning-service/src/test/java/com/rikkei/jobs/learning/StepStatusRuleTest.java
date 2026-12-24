package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.util.StepStatusRule;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class StepStatusRuleTest {

    private static Enrollment enrollment(EnrollmentStatus status, Instant completedAt) {
        Enrollment e = new Enrollment();
        e.setStatus(status);
        e.setCompletedAt(completedAt);
        return e;
    }

    @Test
    void todoWhenNoEnrollment() {
        assertThat(StepStatusRule.initialStatus(null)).isEqualTo(StepStatus.TODO);
    }

    @Test
    void doneWhenCompleted() {
        assertThat(StepStatusRule.initialStatus(enrollment(EnrollmentStatus.COMPLETED, Instant.now())))
                .isEqualTo(StepStatus.DONE);
    }

    @Test
    void doingWhenEnrolledOrInProgress() {
        assertThat(StepStatusRule.initialStatus(enrollment(EnrollmentStatus.ENROLLED, null)))
                .isEqualTo(StepStatus.DOING);
        assertThat(StepStatusRule.initialStatus(enrollment(EnrollmentStatus.IN_PROGRESS, null)))
                .isEqualTo(StepStatus.DOING);
    }

    @Test
    void doneAtUsesCompletedAtOrFallsBackToNow() {
        Instant now = Instant.parse("2026-12-18T00:00:00Z");
        Instant completed = Instant.parse("2026-12-01T00:00:00Z");
        assertThat(StepStatusRule.doneAt(enrollment(EnrollmentStatus.COMPLETED, completed), now)).isEqualTo(completed);
        assertThat(StepStatusRule.doneAt(enrollment(EnrollmentStatus.COMPLETED, null), now)).isEqualTo(now);
    }
}
