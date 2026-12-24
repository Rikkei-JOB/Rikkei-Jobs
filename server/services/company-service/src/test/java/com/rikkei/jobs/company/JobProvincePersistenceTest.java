package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobProvince;
import com.rikkei.jobs.company.repository.JobProvinceRepository;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/** Kiểm thử persistence/migration cho bảng job_provinces và cột jobs.city nới rộng trên H2 (MODE=PostgreSQL). */
class JobProvincePersistenceTest extends CompanyApiTestSupport {

    @Autowired
    protected JobProvinceRepository jobProvinces;

    private Job newJob(UUID companyId) {
        Job job = new Job();
        job.setCompanyId(companyId);
        job.setTitle("JD mẫu");
        job.setCreatedBy(UUID.randomUUID());
        return job;
    }

    @Test
    void savesAndReadsMultipleProvinces() {
        Company c = saveCompany("0300000001", CompanyStatus.ACTIVE);
        Job job = jobs.saveAndFlush(newJob(c.getId()));

        jobProvinces.saveAll(List.of(
            new JobProvince(job.getId(), "HA_NOI"),
            new JobProvince(job.getId(), "HO_CHI_MINH")));
        jobProvinces.flush();

        List<JobProvince> found = jobProvinces.findByJobId(job.getId());
        assertThat(found).extracting(JobProvince::getProvinceCode)
            .containsExactlyInAnyOrder("HA_NOI", "HO_CHI_MINH");
    }

    @Test
    void rejectsDuplicateKeyPair() {
        Company c = saveCompany("0300000002", CompanyStatus.ACTIVE);
        Job job = jobs.saveAndFlush(newJob(c.getId()));

        jobProvinces.saveAndFlush(new JobProvince(job.getId(), "HA_NOI"));

        // Khoá chính (job_id, province_code) không cho trùng: chèn lại cùng cặp phải bị từ chối.
        assertThatThrownBy(() -> jdbc.update(
            "insert into company.job_provinces (job_id, province_code) values (?, ?)",
            job.getId(), "HA_NOI"))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingJobCascadesProvinces() {
        Company c = saveCompany("0300000003", CompanyStatus.ACTIVE);
        Job job = jobs.saveAndFlush(newJob(c.getId()));

        jobProvinces.saveAll(List.of(
            new JobProvince(job.getId(), "HA_NOI"),
            new JobProvince(job.getId(), "DA_NANG")));
        jobProvinces.flush();
        assertThat(jobProvinces.findByJobId(job.getId())).hasSize(2);

        jobs.deleteById(job.getId());
        jobs.flush();

        // FK ON DELETE CASCADE: xoá JD thì các dòng job_provinces biến mất.
        assertThat(jobProvinces.findByJobId(job.getId())).isEmpty();
    }

    @Test
    void savesJobWithCity600Chars() {
        Company c = saveCompany("0300000004", CompanyStatus.ACTIVE);
        Job job = newJob(c.getId());
        job.setCity("x".repeat(600));

        Job saved = jobs.saveAndFlush(job);

        Job found = jobs.findById(saved.getId()).orElseThrow();
        assertThat(found.getCity()).hasSize(600);
    }
}
