package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.entity.JobView;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.rikkei.jobs.company.util.JobRules;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;

/** Kiểm thử ghi lượt xem khi mở chi tiết việc làm công khai và tham số track. */
@TestPropertySource(properties = "app.internal.service-key=test-internal-key")
class PublicJobViewApiTest extends CompanyApiTestSupport {

    private static final String INTERNAL_KEY_HEADER = "X-Internal-Key";
    private static final String INTERNAL_KEY_VALUE = "test-internal-key";

    @Autowired
    private Clock clock;

    private Job visible;
    private Job pending;
    private Job expired;
    private Job lockedCompanyJob;

    @BeforeEach
    void seed() {
        LocalDate today = JobRules.today(clock);
        Company ok = saveCompany("0400000001", CompanyStatus.ACTIVE);
        Company locked = saveCompany("0400000002", CompanyStatus.LOCKED);

        visible = job(ok, JobStatus.APPROVED, today.plusDays(10));
        pending = job(ok, JobStatus.PENDING, today.plusDays(10));
        expired = job(ok, JobStatus.APPROVED, today.minusDays(1));
        lockedCompanyJob = job(locked, JobStatus.APPROVED, today.plusDays(10));
    }

    private Job job(Company company, JobStatus status, LocalDate deadline) {
        Job job = saveJob(company.getId(), status);
        job.setDeadline(deadline);
        return jobs.save(job);
    }

    @Test
    void openingDetailAddsOneViewForGuest() throws Exception {
        mvc.perform(get("/public/jobs/{id}", visible.getId()))
                .andExpect(status().isOk());

        assertThat(jobViews.countByJobId(visible.getId())).isEqualTo(1);
        List<JobView> all = jobViews.findAll();
        assertThat(all).hasSize(1);
        assertThat(all.getFirst().getUserId()).isNull();
    }

    @Test
    void openingDetailStoresUserIdForAnyRole() throws Exception {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();

        mvc.perform(get("/public/jobs/{id}", visible.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(u1, Role.CANDIDATE)))
                .andExpect(status().isOk());
        assertThat(jobViews.findAll())
                .extracting(JobView::getUserId)
                .containsExactly(u1);

        mvc.perform(get("/public/jobs/{id}", visible.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(u2, Role.STAFF)))
                .andExpect(status().isOk());
        assertThat(jobViews.findAll())
                .extracting(JobView::getUserId)
                .containsExactlyInAnyOrder(u1, u2);
    }

    @Test
    void invalidTokenCountsAsGuest() throws Exception {
        mvc.perform(get("/public/jobs/{id}", visible.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer abc"))
                .andExpect(status().isOk());

        assertThat(jobViews.countByJobId(visible.getId())).isEqualTo(1);
        assertThat(jobViews.findAll().getFirst().getUserId()).isNull();
    }

    @Test
    void eachOpenAddsARow() throws Exception {
        UUID u1 = UUID.randomUUID();
        String bearer = "Bearer " + token(u1, Role.CANDIDATE);

        mvc.perform(get("/public/jobs/{id}", visible.getId()).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
        mvc.perform(get("/public/jobs/{id}", visible.getId()).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());

        assertThat(jobViews.countByJobId(visible.getId())).isEqualTo(2);
        assertThat(jobViews.findAll())
                .extracting(JobView::getUserId)
                .containsExactly(u1, u1);
    }

    @Test
    void trackFalseDoesNotRecord() throws Exception {
        mvc.perform(get("/public/jobs/{id}", visible.getId()).param("track", "false"))
                .andExpect(status().isOk());

        assertThat(jobViews.count()).isZero();
    }

    @Test
    void invalidTrackIsBadRequest() throws Exception {
        mvc.perform(get("/public/jobs/{id}", visible.getId()).param("track", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        assertThat(jobViews.count()).isZero();
    }

    @Test
    void hiddenJobsReturn404AndRecordNothing() throws Exception {
        for (UUID id : List.of(pending.getId(), expired.getId(), lockedCompanyJob.getId(), UUID.randomUUID())) {
            mvc.perform(get("/public/jobs/{id}", id))
                    .andExpect(status().isNotFound());
        }

        assertThat(jobViews.count()).isZero();
    }

    @Test
    void listAndInternalContextDoNotRecord() throws Exception {
        mvc.perform(get("/public/jobs"))
                .andExpect(status().isOk());
        mvc.perform(get("/internal/jobs/{id}/application-context", visible.getId())
                        .header(INTERNAL_KEY_HEADER, INTERNAL_KEY_VALUE))
                .andExpect(status().isOk());

        assertThat(jobViews.count()).isZero();
    }
}
