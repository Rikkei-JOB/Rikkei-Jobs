package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.learning.dto.response.MissingSkillResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.dto.response.TopMissingSkillResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingEnrollmentResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingRowResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingSummaryResponse;
import com.rikkei.jobs.learning.entity.CandidateCohort;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.mapper.UpskillingMapper;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.EnrollmentRow;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UpskillingMapperTest {

    private final UpskillingMapper mapper = new UpskillingMapper();

    private CandidateCohort cohort() {
        CandidateCohort c = new CandidateCohort();
        c.setUserId(UUID.randomUUID());
        c.setFullName("Nguyễn Văn A");
        c.setClassCode("JAVA-01");
        c.setCourseName("Java Backend");
        return c;
    }

    private EnrollmentRow row(String status) {
        return new EnrollmentRow(
                UUID.randomUUID(), "LMS-C-1", UUID.randomUUID(), status, 40, new BigDecimal("80"),
                Instant.parse("2026-12-10T08:00:00Z"));
    }

    @Test
    void toRowCopiesCohortFields() {
        CandidateCohort c = cohort();
        TargetResponse target = new TargetResponse(TargetType.POSITION, UUID.randomUUID(), "Dev");
        MissingSkillResponse ms = new MissingSkillResponse(UUID.randomUUID(), "Java", BigDecimal.ONE);
        UpskillingEnrollmentResponse en = mapper.toEnrollment(row("IN_PROGRESS"), "Khoá Java");

        UpskillingRowResponse r = mapper.toRow(c, target, List.of(ms), List.of(en), 70);

        assertThat(r.candidate().userId()).isEqualTo(c.getUserId());
        assertThat(r.candidate().fullName()).isEqualTo("Nguyễn Văn A");
        assertThat(r.classCode()).isEqualTo("JAVA-01");
        assertThat(r.courseName()).isEqualTo("Java Backend");
        assertThat(r.target()).isSameAs(target);
        assertThat(r.missingSkills()).containsExactly(ms);
        assertThat(r.enrollments()).containsExactly(en);
        assertThat(r.readiness()).isEqualTo(70);
    }

    @Test
    void toRowAllowsNullTargetAndReadiness() {
        UpskillingRowResponse r = mapper.toRow(cohort(), null, List.of(), List.of(), null);
        assertThat(r.target()).isNull();
        assertThat(r.readiness()).isNull();
    }

    @Test
    void toRowReplacesNullListsWithEmpty() {
        UpskillingRowResponse r = mapper.toRow(cohort(), null, null, null, null);
        assertThat(r.missingSkills()).isEmpty();
        assertThat(r.enrollments()).isEmpty();
        assertThatThrownBy(() -> r.missingSkills().add(null))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void toEnrollmentMapsStatusAndCourseName() {
        UpskillingEnrollmentResponse e = mapper.toEnrollment(row("COMPLETED"), "Khoá Java");
        assertThat(e.status()).isEqualTo(EnrollmentStatus.COMPLETED);
        assertThat(e.course().lmsCourseId()).isEqualTo("LMS-C-1");
        assertThat(e.course().name()).isEqualTo("Khoá Java");
        assertThat(e.progress()).isEqualTo(40);
        assertThat(e.score()).isEqualByComparingTo("80");
    }

    @Test
    void toEnrollmentFallsBackToLmsCourseId() {
        assertThat(mapper.toEnrollment(row("ENROLLED"), null).course().name()).isEqualTo("LMS-C-1");
        assertThat(mapper.toEnrollment(row("ENROLLED"), "  ").course().name()).isEqualTo("LMS-C-1");
    }

    @Test
    void toMissingSkillFallsBackToSkillId() {
        UUID id = UUID.randomUUID();
        assertThat(mapper.toMissingSkill(id, null, BigDecimal.TEN).name()).isEqualTo(id.toString());
        assertThat(mapper.toMissingSkill(id, "", BigDecimal.TEN).name()).isEqualTo(id.toString());
        assertThat(mapper.toMissingSkill(id, "Java", BigDecimal.TEN).name()).isEqualTo("Java");
    }

    @Test
    void toSummaryKeepsOrder() {
        TopMissingSkillResponse a = new TopMissingSkillResponse(UUID.randomUUID(), "A", 5);
        TopMissingSkillResponse b = new TopMissingSkillResponse(UUID.randomUUID(), "B", 2);
        UpskillingSummaryResponse s = mapper.toSummary(3, 1, List.of(a, b));
        assertThat(s.learningCount()).isEqualTo(3);
        assertThat(s.completedCount()).isEqualTo(1);
        assertThat(s.topMissingSkills()).containsExactly(a, b);
    }

    @Test
    void toEnrollmentRejectsUnknownStatus() {
        assertThatThrownBy(() -> mapper.toEnrollment(row("UNKNOWN"), "x"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
