package com.rikkei.jobs.company;

import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.rikkei.jobs.company.entity.*;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "app.internal.service-key=test-internal-key")
class JobOfferLocationApiTest extends CompanyApiTestSupport {
    @Test void returnsCurrentBranchAndInactiveStatus() throws Exception {
        var company = saveCompany("0100000081", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        var branch = new CompanyBranch();
        branch.setId(UUID.randomUUID()); branch.setCompanyId(company.getId());
        branch.setName("Trụ sở"); branch.setNameLower("trụ sở");
        branch.setAddress("123 Đường mới"); branch.setCity("Hà Nội");
        branch.setStatus(BranchStatus.ACTIVE);
        branch.setCreatedAt(Instant.now()); branch.setUpdatedAt(Instant.now());
        companyBranches.save(branch);
        job.setBranchId(branch.getId()); jobs.save(job);
        mvc.perform(get("/internal/jobs/{id}/offer-location", job.getId())
            .param("companyId", company.getId().toString()).header("X-Internal-Key", "test-internal-key"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.branchName").value("Trụ sở"))
            .andExpect(jsonPath("$.address").value("123 Đường mới"))
            .andExpect(jsonPath("$.branchStatus").value("ACTIVE"));
        branch.setStatus(BranchStatus.INACTIVE); companyBranches.save(branch);
        mvc.perform(get("/internal/jobs/{id}/offer-location", job.getId())
            .param("companyId", company.getId().toString()).header("X-Internal-Key", "test-internal-key"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.branchStatus").value("INACTIVE"));
    }

    @Test void missingBranchWrongCompanyAndAuthentication() throws Exception {
        var company = saveCompany("0100000082", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        mvc.perform(get("/internal/jobs/{id}/offer-location", job.getId()).param("companyId", company.getId().toString()))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/jobs/{id}/offer-location", job.getId())
            .param("companyId", company.getId().toString()).header("X-Internal-Key", "test-internal-key"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.branchId").doesNotExist());
        mvc.perform(get("/internal/jobs/{id}/offer-location", job.getId())
            .param("companyId", UUID.randomUUID().toString()).header("X-Internal-Key", "test-internal-key"))
            .andExpect(status().isNotFound());
    }
}
