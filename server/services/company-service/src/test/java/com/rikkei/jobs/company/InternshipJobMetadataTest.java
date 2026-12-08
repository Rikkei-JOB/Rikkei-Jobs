package com.rikkei.jobs.company;

import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.common.config.security.principle.Role;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InternshipJobMetadataTest extends CompanyApiTestSupport {
    @Test void internalDemandsOnlyExposeApprovedInternships() throws Exception {
        var company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        var approved = saveJob(company.getId(), com.rikkei.jobs.company.entity.JobStatus.APPROVED);
        approved.setType(com.rikkei.jobs.company.entity.JobType.INTERNSHIP);
        jobs.saveAndFlush(approved);
        saveJob(company.getId(), com.rikkei.jobs.company.entity.JobStatus.DRAFT);
        mvc.perform(get("/internal/jobs/internship-demands")).andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/jobs/internship-demands").header("X-Internal-Key", "dev-internal-key"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].jobId").value(approved.getId().toString()));
    }

    @Test void savesAndReturnsInternshipMetadata() throws Exception {
        var company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        mvc.perform(post("/jobs").header("Authorization", "Bearer " + token(HR1, Role.HR))
            .contentType(MediaType.APPLICATION_JSON).content("""
                {"title":"IOC Internship","type":"INTERNSHIP","preferredBatch":"IOC-JB-2026-12","durationWeeks":12}
                """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.preferredBatch").value("IOC-JB-2026-12"))
            .andExpect(jsonPath("$.durationWeeks").value(12));
    }

    @Test void rejectsFractionalDurationOnUpdate() throws Exception {
        var company=saveCompany("1000000001",CompanyStatus.ACTIVE);linkHr(HR1,company.getId());
        var job=saveJob(company.getId(),com.rikkei.jobs.company.entity.JobStatus.DRAFT);
        mvc.perform(put("/jobs/{id}",job.getId()).header("Authorization","Bearer "+token(HR1,Role.HR))
            .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"IOC\",\"type\":\"INTERNSHIP\",\"durationWeeks\":1.5}"))
            .andExpect(status().isBadRequest());
    }
    @Test void rejectsInvalidDurationAndMetadataOnOtherTypes() throws Exception {
        var company = saveCompany("1000000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        for (String json : new String[] {
            "{\"title\":\"IOC\",\"type\":\"INTERNSHIP\",\"durationWeeks\":1.5}",
            "{\"title\":\"IOC\",\"type\":\"INTERNSHIP\",\"durationWeeks\":0}",
            "{\"title\":\"IOC\",\"type\":\"INTERNSHIP\",\"durationWeeks\":-1}",
            "{\"title\":\"IOC\",\"type\":\"FULLTIME\",\"durationWeeks\":12}",
            "{\"title\":\"IOC\",\"type\":\"INTERNSHIP\",\"preferredBatch\":\" \"}"
        }) mvc.perform(post("/jobs").header("Authorization", "Bearer " + token(HR1, Role.HR))
            .contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isBadRequest());
    }
}
