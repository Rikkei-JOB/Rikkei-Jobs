package com.rikkei.jobs.company;

import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.rikkei.jobs.company.entity.*;
import com.rikkei.jobs.common.config.security.principle.Role;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BulkMatchApiTest extends CompanyApiTestSupport {
    @Test void emptyBatchReturnsEmptyItems() throws Exception {
        var company = saveCompany("0100000012", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        mvc.perform(post("/internal/jobs/{id}/match-scores", job.getId())
            .header("X-Internal-Key", "dev-internal-key")
            .header("Authorization", "Bearer " + token(Role.STAFF))
            .contentType(MediaType.APPLICATION_JSON).content("{\"userIds\":[]}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }
    @Test void serviceKeyAloneCannotReadScores() throws Exception {
        mvc.perform(post("/internal/jobs/{id}/match-scores", java.util.UUID.randomUUID())
            .header("X-Internal-Key", "dev-internal-key")
            .contentType(MediaType.APPLICATION_JSON).content("{\"userIds\":[]}"))
            .andExpect(status().isUnauthorized());
    }

    @Test void wrongCompanyIsHiddenEvenForEmptyBatchAndCandidateIsForbidden() throws Exception {
        var company=saveCompany("0100000013",CompanyStatus.ACTIVE);
        var other=saveCompany("0100000014",CompanyStatus.ACTIVE);
        linkHr(HR1,other.getId());
        var job=saveJob(company.getId(),JobStatus.APPROVED);
        mvc.perform(post("/internal/jobs/{id}/match-scores",job.getId())
            .header("X-Internal-Key","dev-internal-key").header("Authorization","Bearer "+token(HR1,Role.HR))
            .contentType("application/json").content("{\"userIds\":[]}"))
            .andExpect(status().isNotFound());
        mvc.perform(post("/internal/jobs/{id}/match-scores",job.getId())
            .header("X-Internal-Key","dev-internal-key").header("Authorization","Bearer "+token(Role.CANDIDATE))
            .contentType("application/json").content("{\"userIds\":[]}"))
            .andExpect(status().isForbidden());
    }
    @Test void rejectsMissingKeyAndOversizedBatch() throws Exception {
        String users=java.util.stream.IntStream.range(0,101).mapToObj(i->"\""+java.util.UUID.randomUUID()+"\"")
            .collect(java.util.stream.Collectors.joining(","));
        mvc.perform(post("/internal/jobs/{id}/match-scores",java.util.UUID.randomUUID())
            .header("X-Internal-Key","dev-internal-key").header("Authorization","Bearer "+token(Role.STAFF))
            .contentType("application/json").content("{\"userIds\":["+users+"]}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/internal/jobs/{id}/match-scores",java.util.UUID.randomUUID())
            .header("Authorization","Bearer "+token(Role.STAFF))
            .contentType("application/json").content("{\"userIds\":[]}"))
            .andExpect(status().isUnauthorized());
    }
}
