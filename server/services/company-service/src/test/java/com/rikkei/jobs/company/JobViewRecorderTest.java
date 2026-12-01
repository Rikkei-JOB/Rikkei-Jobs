package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.entity.JobView;
import com.rikkei.jobs.company.service.impl.JobViewRecorder;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Kiểm thử ghi lượt xem chi tiết JD trong transaction riêng và không ném lỗi. */
class JobViewRecorderTest extends CompanyApiTestSupport {

    @Autowired JobViewRecorder recorder;

    private Job job;

    @BeforeEach
    void seed() {
        Company company = saveCompany("0300000001", CompanyStatus.ACTIVE);
        job = saveJob(company.getId(), JobStatus.APPROVED);
    }

    @Test
    void recordsGuestViewWithClockTime() {
        Instant before = Instant.now();
        recorder.record(job.getId(), null);
        Instant after = Instant.now();

        List<JobView> all = jobViews.findAll();
        assertThat(all).hasSize(1);
        JobView saved = all.getFirst();
        assertThat(saved.getJobId()).isEqualTo(job.getId());
        assertThat(saved.getUserId()).isNull();
        assertThat(saved.getViewedAt()).isBetween(before.minusMillis(1), after.plusMillis(1));
    }

    @Test
    void recordsViewForUser() {
        UUID userId = UUID.randomUUID();

        recorder.record(job.getId(), userId);

        List<JobView> all = jobViews.findAll();
        assertThat(all).hasSize(1);
        assertThat(all.getFirst().getJobId()).isEqualTo(job.getId());
        assertThat(all.getFirst().getUserId()).isEqualTo(userId);
    }

    @Test
    void everyCallAddsARow() {
        UUID userId = UUID.randomUUID();

        recorder.record(job.getId(), userId);
        recorder.record(job.getId(), userId);

        assertThat(jobViews.findAll()).hasSize(2);
    }

    @Test
    void unknownJobIsSwallowed() {
        assertThatCode(() -> recorder.record(UUID.randomUUID(), null))
                .doesNotThrowAnyException();
        assertThat(jobViews.count()).isZero();
    }
}
