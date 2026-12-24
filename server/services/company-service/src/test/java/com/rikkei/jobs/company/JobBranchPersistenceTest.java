package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyBranch;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** Kiểm thử persistence/migration cho cột jobs.branch_id và hai truy vấn chi nhánh trên H2 (MODE=PostgreSQL). */
class JobBranchPersistenceTest extends CompanyApiTestSupport {

    private Job newJob(UUID companyId) {
        Job job = new Job();
        job.setCompanyId(companyId);
        job.setTitle("JD mẫu");
        job.setCreatedBy(UUID.randomUUID());
        return job;
    }

    @Test
    void savesJobWithBranchId() {
        Company c = saveCompany("0300000001", CompanyStatus.ACTIVE);
        CompanyBranch branch = saveBranch(c.getId(), "Hà Nội", "Hà Nội", "Số 1 đường ABC", BranchStatus.ACTIVE);

        Job job = newJob(c.getId());
        job.setBranchId(branch.getId());
        Job saved = jobs.saveAndFlush(job);

        Job found = jobs.findById(saved.getId()).orElseThrow();
        assertThat(found.getBranchId()).isEqualTo(branch.getId());
    }

    @Test
    void jobWithoutBranchKeepsNull() {
        Company c = saveCompany("0300000002", CompanyStatus.ACTIVE);
        Job saved = jobs.saveAndFlush(newJob(c.getId()));

        Job found = jobs.findById(saved.getId()).orElseThrow();
        assertThat(found.getBranchId()).isNull();
    }

    @Test
    void rejectsUnknownBranchId() {
        Company c = saveCompany("0300000003", CompanyStatus.ACTIVE);
        Job job = newJob(c.getId());
        job.setBranchId(UUID.randomUUID());

        assertThatThrownBy(() -> jobs.saveAndFlush(job))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void existsByCompanyIdAndStatusDistinguishesStatuses() {
        Company c = saveCompany("0300000004", CompanyStatus.ACTIVE);
        Company other = saveCompany("0300000005", CompanyStatus.ACTIVE);
        saveBranch(c.getId(), "Chi nhánh ngừng", "Hà Nội", "Số 2 đường ABC", BranchStatus.INACTIVE);

        assertThat(companyBranches.existsByCompanyIdAndStatus(c.getId(), BranchStatus.ACTIVE)).isFalse();
        assertThat(companyBranches.existsByCompanyIdAndStatus(c.getId(), BranchStatus.INACTIVE)).isTrue();

        saveBranch(c.getId(), "Chi nhánh hoạt động", "Hà Nội", "Số 3 đường ABC", BranchStatus.ACTIVE);
        assertThat(companyBranches.existsByCompanyIdAndStatus(c.getId(), BranchStatus.ACTIVE)).isTrue();

        assertThat(companyBranches.existsByCompanyIdAndStatus(other.getId(), BranchStatus.ACTIVE)).isFalse();
    }

    @Test
    void findNameByIdReturnsNameOrEmpty() {
        Company c = saveCompany("0300000006", CompanyStatus.ACTIVE);
        CompanyBranch branch = saveBranch(c.getId(), "Đà Nẵng", "Đà Nẵng", "Số 4 đường ABC", BranchStatus.ACTIVE);

        assertThat(companyBranches.findNameById(branch.getId())).contains("Đà Nẵng");
        assertThat(companyBranches.findNameById(UUID.randomUUID())).isEmpty();
    }
}
