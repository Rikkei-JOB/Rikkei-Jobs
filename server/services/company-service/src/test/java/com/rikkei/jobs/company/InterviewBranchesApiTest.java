package com.rikkei.jobs.company;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử GET /internal/jobs/{jobId}/interview-branches (chi nhánh theo tỉnh của JD cho lịch phỏng vấn). */
@TestPropertySource(properties = "app.internal.service-key=test-internal-key")
class InterviewBranchesApiTest extends CompanyApiTestSupport {

    private ResultActions call(Object jobId, Object companyId) throws Exception {
        return mvc.perform(get("/internal/jobs/{id}/interview-branches", jobId)
            .param("companyId", companyId.toString()).header("X-Internal-Key", "test-internal-key"));
    }

    @Test void returnsProvincesAndBranches() throws Exception {
        var company = saveCompany("0100000201", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI", "DA_NANG");
        saveBranch(company.getId(), "Chi nhánh Đà Nẵng", "Đà Nẵng", "2 Bạch Đằng", BranchStatus.ACTIVE, "DA_NANG");
        saveBranch(company.getId(), "Chi nhánh Hà Nội", "Hà Nội", "1 Phố Huế", BranchStatus.ACTIVE, "HA_NOI");
        call(job.getId(), company.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.jobId").value(job.getId().toString()))
            .andExpect(jsonPath("$.companyId").value(company.getId().toString()))
            .andExpect(jsonPath("$.provinces[0].code").value("HA_NOI"))
            .andExpect(jsonPath("$.provinces[0].name").value("Hà Nội"))
            .andExpect(jsonPath("$.provinces[1].code").value("DA_NANG"))
            .andExpect(jsonPath("$.branches[0].provinceCode").value("HA_NOI"))
            .andExpect(jsonPath("$.branches[1].provinceCode").value("DA_NANG"))
            .andExpect(jsonPath("$.branches[*].id").isNotEmpty())
            .andExpect(jsonPath("$.branches[0].name").value("Chi nhánh Hà Nội"))
            .andExpect(jsonPath("$.branches[0].address").value("1 Phố Huế"))
            .andExpect(jsonPath("$.branches[0].city").value("Hà Nội"))
            .andExpect(jsonPath("$.branches[1].name").value("Chi nhánh Đà Nẵng"))
            .andExpect(jsonPath("$.branches[1].address").value("2 Bạch Đằng"))
            .andExpect(jsonPath("$.branches[1].city").value("Đà Nẵng"));
    }

    @Test void excludesInactiveAndOtherCompany() throws Exception {
        var company = saveCompany("0100000202", CompanyStatus.ACTIVE);
        var other = saveCompany("0100000203", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveJobProvinces(job.getId(), "HA_NOI");
        saveBranch(company.getId(), "Đang hoạt động", "Hà Nội", "Địa chỉ 1", BranchStatus.ACTIVE, "HA_NOI");
        saveBranch(company.getId(), "Ngừng hoạt động", "Hà Nội", "Địa chỉ 2", BranchStatus.INACTIVE, "HA_NOI");
        saveBranch(other.getId(), "Của công ty khác", "Hà Nội", "Địa chỉ 3", BranchStatus.ACTIVE, "HA_NOI");
        call(job.getId(), company.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.branches.length()").value(1))
            .andExpect(jsonPath("$.branches[0].name").value("Đang hoạt động"));
    }

    @Test void jobWithoutProvincesReturnsEmptyArrays() throws Exception {
        var company = saveCompany("0100000204", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        saveBranch(company.getId(), "Chi nhánh", "Hà Nội", "Địa chỉ", BranchStatus.ACTIVE, "HA_NOI");
        call(job.getId(), company.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.provinces").isEmpty())
            .andExpect(jsonPath("$.branches").isEmpty());
    }

    @Test void rejectsMissingAndWrongKey() throws Exception {
        var company = saveCompany("0100000205", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        var path = "/internal/jobs/{id}/interview-branches";
        mvc.perform(get(path, job.getId()).param("companyId", company.getId().toString()))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_SERVICE_KEY"));
        mvc.perform(get(path, job.getId()).param("companyId", company.getId().toString())
                .header("X-Internal-Key", "sai-khoa"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get(path, job.getId()).param("companyId", company.getId().toString())
                .header("Authorization", "Bearer " + token(UUID.randomUUID(), com.rikkei.jobs.common.config.security.principle.Role.HR)))
            .andExpect(status().isUnauthorized());
    }

    @Test void wrongCompanyOrUnknownJobIs404() throws Exception {
        var company = saveCompany("0100000206", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        call(job.getId(), UUID.randomUUID()).andExpect(status().isNotFound());
        call(UUID.randomUUID(), company.getId()).andExpect(status().isNotFound());
    }

    @Test void malformedIdsAre400() throws Exception {
        var company = saveCompany("0100000207", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        call(job.getId(), "abc").andExpect(status().isBadRequest());
    }
}
