package com.rikkei.jobs.company;

import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "app.internal.service-key=test-internal-key")
class JobOfferBranchesApiTest extends CompanyApiTestSupport {
    private static final String PATH = "/internal/jobs/{id}/offer-branches";

    private ResultActions options(UUID jobId, UUID companyId) throws Exception {
        return mvc.perform(get(PATH, jobId).param("companyId", companyId.toString())
            .header("X-Internal-Key", "test-internal-key"));
    }

    @Test void returnsOnlyActiveCompanyBranchesInJobProvinces() throws Exception {
        var company = saveCompany("0100000310", CompanyStatus.ACTIVE);
        var other = saveCompany("0100000311", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI", "DA_NANG");
        var haNoi = saveBranch(company.getId(), "Hà Nội", "Hà Nội", "Địa chỉ 1", BranchStatus.ACTIVE, "HA_NOI");
        var daNang = saveBranch(company.getId(), "Đà Nẵng", "Đà Nẵng", "Địa chỉ 2", BranchStatus.ACTIVE, "DA_NANG");
        saveBranch(company.getId(), "Đã đóng", "Hà Nội", "Địa chỉ 3", BranchStatus.INACTIVE, "HA_NOI");
        saveBranch(other.getId(), "Công ty khác", "Hà Nội", "Địa chỉ 4", BranchStatus.ACTIVE, "HA_NOI");
        saveBranch(company.getId(), "Hải Phòng", "Hải Phòng", "Địa chỉ 5", BranchStatus.ACTIVE, "HAI_PHONG");
        job.setBranchId(daNang.getId());
        jobs.save(job);

        options(job.getId(), company.getId()).andExpect(status().isOk())
            .andExpect(jsonPath("$.defaultBranchId").value(daNang.getId().toString()))
            .andExpect(jsonPath("$.branches.length()").value(2))
            .andExpect(jsonPath("$.branches[0].id").value(haNoi.getId().toString()))
            .andExpect(jsonPath("$.branches[1].id").value(daNang.getId().toString()));
    }

    @Test void defaultsOnlyToExplicitEligibleJobBranch() throws Exception {
        var company = saveCompany("0100000312", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI");
        saveBranch(company.getId(), "Hà Nội", "Hà Nội", "Địa chỉ 1", BranchStatus.ACTIVE, "HA_NOI");
        options(job.getId(), company.getId()).andExpect(status().isOk())
            .andExpect(jsonPath("$.defaultBranchId").isEmpty())
            .andExpect(jsonPath("$.branches.length()").value(1));

        var outside = saveBranch(company.getId(), "Đà Nẵng", "Đà Nẵng", "Địa chỉ 2", BranchStatus.ACTIVE, "DA_NANG");
        job.setBranchId(outside.getId());
        jobs.save(job);
        options(job.getId(), company.getId()).andExpect(status().isOk())
            .andExpect(jsonPath("$.defaultBranchId").isEmpty())
            .andExpect(jsonPath("$.branches.length()").value(1));
    }

    @Test void jobWithoutProvincesReturnsNoOptionsAndRequiresCompanyAndKey() throws Exception {
        var company = saveCompany("0100000313", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        options(job.getId(), company.getId()).andExpect(status().isOk())
            .andExpect(jsonPath("$.defaultBranchId").isEmpty()).andExpect(jsonPath("$.branches").isEmpty());
        options(job.getId(), UUID.randomUUID()).andExpect(status().isNotFound());
        mvc.perform(get(PATH, job.getId()).param("companyId", company.getId().toString()))
            .andExpect(status().isUnauthorized());
    }
}
