package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.entity.JobView;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class JobViewPersistenceTest extends CompanyApiTestSupport {

    @Autowired JdbcTemplate jdbc;

    @Test
    void savesViewForGuest() {
        Company company = saveCompany("0300000001", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        JobView saved = jobViews.save(new JobView(job.getId(), null, Instant.parse("2026-11-30T01:00:00Z")));

        JobView found = jobViews.findById(saved.getId()).orElseThrow();
        assertThat(found.getId()).isNotNull();
        assertThat(found.getUserId()).isNull();
        assertThat(found.getViewedAt()).isEqualTo(Instant.parse("2026-11-30T01:00:00Z"));
    }

    @Test
    void deletingJobCascadesToViews() {
        Company company = saveCompany("0300000002", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        jobViews.save(new JobView(job.getId(), UUID.randomUUID(), Instant.parse("2026-11-30T01:00:00Z")));
        jobViews.save(new JobView(job.getId(), null, Instant.parse("2026-11-30T02:00:00Z")));

        jdbc.update("delete from company.jobs where id = ?", job.getId());

        assertThat(jobViews.countByJobId(job.getId())).isZero();
    }

    @Test
    void rejectsViewForUnknownJob() {
        assertThatThrownBy(() -> jdbc.update(
                "insert into company.job_views (id, job_id, viewed_at) values (?, ?, ?)",
                UUID.randomUUID(), UUID.randomUUID(), Timestamp.from(Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void viewedAtIsRequired() {
        Company company = saveCompany("0300000003", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        assertThatThrownBy(() -> jdbc.update(
                "insert into company.job_views (id, job_id) values (?, ?)",
                UUID.randomUUID(), job.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
