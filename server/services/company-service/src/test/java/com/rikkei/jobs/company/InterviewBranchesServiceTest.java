package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.company.dto.response.InterviewBranchItem;
import com.rikkei.jobs.company.dto.response.InterviewBranchesResponse;
import com.rikkei.jobs.company.dto.response.ProvinceResponse;
import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyBranch;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.service.JobContextService;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Nghiệp vụ lấy chi nhánh theo tỉnh của JD cho phỏng vấn (kiểm trực tiếp ở tầng service). */
class InterviewBranchesServiceTest extends CompanyApiTestSupport {

    @Autowired JobContextService jobContext;

    @Test
    void listsActiveBranchesOfJobProvincesInCatalogOrder() {
        Company company = saveCompany("2101000000", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "DA_NANG", "HA_NOI");
        saveBranch(company.getId(), "B Hà Nội", "Hà Nội", "2 Phố B", BranchStatus.ACTIVE, "HA_NOI");
        CompanyBranch a = saveBranch(company.getId(), "A Hà Nội", "Hà Nội", "1 Phố A", BranchStatus.ACTIVE, "HA_NOI");
        saveBranch(company.getId(), "Đà Nẵng 1", "Đà Nẵng", "3 Phố C", BranchStatus.ACTIVE, "DA_NANG");

        InterviewBranchesResponse res = jobContext.interviewBranches(job.getId(), company.getId());

        assertThat(res.jobId()).isEqualTo(job.getId());
        assertThat(res.companyId()).isEqualTo(company.getId());
        assertThat(res.provinces()).extracting(ProvinceResponse::code).containsExactly("HA_NOI", "DA_NANG");
        assertThat(res.branches()).extracting(InterviewBranchItem::name)
            .containsExactly("A Hà Nội", "B Hà Nội", "Đà Nẵng 1");
        InterviewBranchItem first = res.branches().get(0);
        assertThat(first.id()).isEqualTo(a.getId());
        assertThat(first.address()).isEqualTo("1 Phố A");
        assertThat(first.provinceCode()).isEqualTo("HA_NOI");
        assertThat(first.city()).isEqualTo("Hà Nội");
    }

    @Test
    void excludesInactiveOtherProvinceOtherCompanyAndNullProvince() {
        Company company = saveCompany("2102000000", CompanyStatus.ACTIVE);
        Company other = saveCompany("2103000000", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI");
        saveBranch(company.getId(), "Hợp lệ", "Hà Nội", "1 Phố A", BranchStatus.ACTIVE, "HA_NOI");
        saveBranch(company.getId(), "Đã ngừng", "Hà Nội", "2 Phố B", BranchStatus.INACTIVE, "HA_NOI");
        saveBranch(company.getId(), "Khác tỉnh", "TP HCM", "3 Phố C", BranchStatus.ACTIVE, "HO_CHI_MINH");
        saveBranch(other.getId(), "Công ty khác", "Hà Nội", "4 Phố D", BranchStatus.ACTIVE, "HA_NOI");
        saveBranch(company.getId(), "Chưa gán tỉnh", "Hà Nội", "5 Phố E", BranchStatus.ACTIVE, null);

        InterviewBranchesResponse res = jobContext.interviewBranches(job.getId(), company.getId());

        assertThat(res.branches()).extracting(InterviewBranchItem::name).containsExactly("Hợp lệ");
    }

    @Test
    void jobWithoutProvincesReturnsEmptyLists() {
        Company company = saveCompany("2104000000", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        saveBranch(company.getId(), "Chi nhánh", "Hà Nội", "1 Phố A", BranchStatus.ACTIVE, "HA_NOI");

        InterviewBranchesResponse res = jobContext.interviewBranches(job.getId(), company.getId());

        assertThat(res.provinces()).isEmpty();
        assertThat(res.branches()).isEmpty();
    }

    @Test
    void legacyDirectBranchIsNotUsed() {
        Company company = saveCompany("2105000000", CompanyStatus.ACTIVE);
        CompanyBranch branch = saveBranch(company.getId(), "Chi nhánh cũ", "Hà Nội", "1 Phố A",
            BranchStatus.ACTIVE, "HA_NOI");
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        job.setBranchId(branch.getId());
        jobs.save(job);

        InterviewBranchesResponse res = jobContext.interviewBranches(job.getId(), company.getId());

        assertThat(res.provinces()).isEmpty();
        assertThat(res.branches()).isEmpty();
    }

    @Test
    void unknownJobAndWrongCompanyThrowNotFound() {
        Company company = saveCompany("2106000000", CompanyStatus.ACTIVE);
        Company other = saveCompany("2107000000", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);

        assertThatThrownBy(() -> jobContext.interviewBranches(UUID.randomUUID(), company.getId()))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("Không tìm thấy JD");
        assertThatThrownBy(() -> jobContext.interviewBranches(job.getId(), other.getId()))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("Không tìm thấy JD");
    }
}
