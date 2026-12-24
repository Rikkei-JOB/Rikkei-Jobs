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

    private org.springframework.test.web.servlet.ResultActions callOffer(UUID jobId, UUID companyId) throws Exception {
        return mvc.perform(get("/internal/jobs/{id}/offer-location", jobId)
            .param("companyId", companyId.toString()).header("X-Internal-Key", "test-internal-key"));
    }

    @Test void inferredFromSingleProvinceAndSingleActiveBranch() throws Exception {
        var company = saveCompany("0100000091", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI");
        var branch = saveBranch(company.getId(), "Chi nhánh Hà Nội", "Hà Nội", "1 Phố Huế", BranchStatus.ACTIVE, "HA_NOI");
        callOffer(job.getId(), company.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.branchId").value(branch.getId().toString()))
            .andExpect(jsonPath("$.branchName").value("Chi nhánh Hà Nội"))
            .andExpect(jsonPath("$.address").value("1 Phố Huế"))
            .andExpect(jsonPath("$.city").value("Hà Nội"))
            .andExpect(jsonPath("$.branchStatus").value("ACTIVE"));
    }

    @Test void inferenceIgnoresInactiveAndPicksTheOnlyActive() throws Exception {
        var company = saveCompany("0100000092", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI");
        saveBranch(company.getId(), "Cũ", "Hà Nội", "Địa chỉ cũ", BranchStatus.INACTIVE, "HA_NOI");
        var active = saveBranch(company.getId(), "Mới", "Hà Nội", "Địa chỉ mới", BranchStatus.ACTIVE, "HA_NOI");
        callOffer(job.getId(), company.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.branchId").value(active.getId().toString()))
            .andExpect(jsonPath("$.branchStatus").value("ACTIVE"));

        var company2 = saveCompany("0100000093", CompanyStatus.ACTIVE);
        var job2 = saveJob(company2.getId(), JobStatus.APPROVED);
        saveJobProvinces(job2.getId(), "HA_NOI");
        saveBranch(company2.getId(), "Chỉ ngừng", "Hà Nội", "Địa chỉ", BranchStatus.INACTIVE, "HA_NOI");
        callOffer(job2.getId(), company2.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.branchId").doesNotExist())
            .andExpect(jsonPath("$.branchName").doesNotExist())
            .andExpect(jsonPath("$.branchStatus").doesNotExist());
    }

    @Test void noInferenceWhenAmbiguous() throws Exception {
        var company = saveCompany("0100000094", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI");
        saveBranch(company.getId(), "HN 1", "Hà Nội", "Địa chỉ 1", BranchStatus.ACTIVE, "HA_NOI");
        saveBranch(company.getId(), "HN 2", "Hà Nội", "Địa chỉ 2", BranchStatus.ACTIVE, "HA_NOI");
        callOffer(job.getId(), company.getId())
            .andExpect(status().isOk()).andExpect(jsonPath("$.branchId").doesNotExist());

        var company2 = saveCompany("0100000095", CompanyStatus.ACTIVE);
        var twoProvinces = saveJob(company2.getId(), JobStatus.APPROVED);
        saveJobProvinces(twoProvinces.getId(), "HA_NOI", "DA_NANG");
        saveBranch(company2.getId(), "HN", "Hà Nội", "Địa chỉ HN", BranchStatus.ACTIVE, "HA_NOI");
        saveBranch(company2.getId(), "ĐN", "Đà Nẵng", "Địa chỉ ĐN", BranchStatus.ACTIVE, "DA_NANG");
        callOffer(twoProvinces.getId(), company2.getId())
            .andExpect(status().isOk()).andExpect(jsonPath("$.branchId").doesNotExist());

        var noProvince = saveJob(company2.getId(), JobStatus.APPROVED);
        callOffer(noProvince.getId(), company2.getId())
            .andExpect(status().isOk()).andExpect(jsonPath("$.branchId").doesNotExist());
    }

    @Test void noInferenceFromOtherCompanyOrNullProvince() throws Exception {
        var company = saveCompany("0100000096", CompanyStatus.ACTIVE);
        var other = saveCompany("0100000097", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI");
        saveBranch(other.getId(), "Của công ty khác", "Hà Nội", "Địa chỉ khác", BranchStatus.ACTIVE, "HA_NOI");
        saveBranch(company.getId(), "Chưa có tỉnh", "Hà Nội", "Địa chỉ", BranchStatus.ACTIVE, null);
        callOffer(job.getId(), company.getId())
            .andExpect(status().isOk()).andExpect(jsonPath("$.branchId").doesNotExist());
    }

    @Test void directBranchWinsOverInference() throws Exception {
        var company = saveCompany("0100000098", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI");
        saveBranch(company.getId(), "HN", "Hà Nội", "Địa chỉ HN", BranchStatus.ACTIVE, "HA_NOI");
        var direct = saveBranch(company.getId(), "ĐN", "Đà Nẵng", "Địa chỉ ĐN", BranchStatus.ACTIVE, "DA_NANG");
        job.setBranchId(direct.getId()); jobs.save(job);
        callOffer(job.getId(), company.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.branchId").value(direct.getId().toString()))
            .andExpect(jsonPath("$.branchName").value("ĐN"));
    }

    @Test void inferenceDoesNotPersist() throws Exception {
        var company = saveCompany("0100000099", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI");
        saveBranch(company.getId(), "HN", "Hà Nội", "Địa chỉ HN", BranchStatus.ACTIVE, "HA_NOI");
        callOffer(job.getId(), company.getId()).andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertNull(jobs.findById(job.getId()).orElseThrow().getBranchId());
    }
}
