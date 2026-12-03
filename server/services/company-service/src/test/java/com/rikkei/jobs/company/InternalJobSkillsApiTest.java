package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.rikkei.jobs.company.util.JobRules;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "app.internal.service-key=test-internal-key")
class InternalJobSkillsApiTest extends CompanyApiTestSupport {

    private static final String KEY = "X-Internal-Key";
    private static final String KEY_VALUE = "test-internal-key";

    private static final UUID SKILL_1 = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID SKILL_2 = UUID.fromString("00000000-0000-0000-0001-000000000002");
    private static final UUID SKILL_3 = UUID.fromString("00000000-0000-0000-0001-000000000003");
    private static final UUID SKILL_4 = UUID.fromString("00000000-0000-0000-0001-000000000004");

    @Autowired
    private ObjectMapper json;

    @Test
    void approvedJobReturnsAllSkillsWithRequiredAndMinScore() throws Exception {
        Company company = saveCompany("0100000101", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        jobSkills.save(new JobSkill(job.getId(), SKILL_1, true, 60));
        jobSkills.save(new JobSkill(job.getId(), SKILL_2, true, 70));
        jobSkills.save(new JobSkill(job.getId(), SKILL_3, false, 40));

        String body = mvc.perform(get("/internal/jobs/{id}/skills", job.getId()).header(KEY, KEY_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(job.getId().toString()))
                .andExpect(jsonPath("$.title").value("JD mẫu"))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.skills.length()").value(3))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        JsonNode root = json.readTree(body);
        assertThat(root.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("jobId", "title", "status", "skills");

        List<JsonNode> skillNodes = new ArrayList<>();
        root.get("skills").forEach(skillNodes::add);
        assertThat(skillNodes).allSatisfy(node -> assertThat(node.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("skillId", "required", "minScore"));
        assertThat(skillNodes)
                .extracting(
                        n -> n.get("skillId").asText(),
                        n -> n.get("required").asBoolean(),
                        n -> n.get("minScore").asInt())
                .containsExactlyInAnyOrder(
                        tuple(SKILL_1.toString(), true, 60),
                        tuple(SKILL_2.toString(), true, 70),
                        tuple(SKILL_3.toString(), false, 40));
    }

    @Test
    void closedJobPastDeadlineIsAllowed() throws Exception {
        Company company = saveCompany("0100000102", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.CLOSED);
        job.setDeadline(LocalDate.now(JobRules.ZONE).minusDays(7));
        jobs.save(job);
        jobSkills.save(new JobSkill(job.getId(), SKILL_1, true, 60));

        mvc.perform(get("/internal/jobs/{id}/skills", job.getId()).header(KEY, KEY_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(job.getId().toString()))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.skills.length()").value(1));
    }

    @Test
    void approvedJobPastDeadlineIsAllowed() throws Exception {
        Company company = saveCompany("0100000103", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        job.setDeadline(LocalDate.now(JobRules.ZONE).minusDays(7));
        jobs.save(job);
        jobSkills.save(new JobSkill(job.getId(), SKILL_1, true, 60));

        mvc.perform(get("/internal/jobs/{id}/skills", job.getId()).header(KEY, KEY_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(job.getId().toString()))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.skills.length()").value(1));
    }

    @ParameterizedTest
    @EnumSource(value = JobStatus.class, names = {"DRAFT", "PENDING", "REJECTED"})
    void draftPendingRejectedAndUnknownJobAre404(JobStatus status) throws Exception {
        Company company = saveCompany("0100000104", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), status);
        jobSkills.save(new JobSkill(job.getId(), SKILL_1, true, 60));

        mvc.perform(get("/internal/jobs/{id}/skills", job.getId()).header(KEY, KEY_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Không tìm thấy JD"));
    }

    @Test
    void unknownJobIs404() throws Exception {
        mvc.perform(get("/internal/jobs/{id}/skills", UUID.randomUUID()).header(KEY, KEY_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Không tìm thấy JD"));
    }

    @Test
    void malformedIdIs400() throws Exception {
        mvc.perform(get("/internal/jobs/khong-phai-uuid/skills").header(KEY, KEY_VALUE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void jobWithoutSkillsReturnsEmptyList() throws Exception {
        Company company = saveCompany("0100000105", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);

        mvc.perform(get("/internal/jobs/{id}/skills", job.getId()).header(KEY, KEY_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(job.getId().toString()))
                .andExpect(jsonPath("$.skills").isArray())
                .andExpect(jsonPath("$.skills").isEmpty());
    }

    @Test
    void responseHasNoCompanyFieldsAndOtherJobSkillsAreExcluded() throws Exception {
        Company company = saveCompany("0100000106", CompanyStatus.ACTIVE);
        Job first = saveJob(company.getId(), JobStatus.APPROVED);
        Job second = saveJob(company.getId(), JobStatus.APPROVED);
        jobSkills.save(new JobSkill(first.getId(), SKILL_1, true, 65));
        jobSkills.save(new JobSkill(second.getId(), SKILL_4, false, 50));

        String body = mvc.perform(get("/internal/jobs/{id}/skills", first.getId()).header(KEY, KEY_VALUE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyId").doesNotExist())
                .andExpect(jsonPath("$.companyName").doesNotExist())
                .andExpect(jsonPath("$.companyLocked").doesNotExist())
                .andExpect(jsonPath("$.skills.length()").value(1))
                .andExpect(jsonPath("$.skills[0].skillId").value(SKILL_1.toString()))
                .andExpect(jsonPath("$.skills[0].required").value(true))
                .andExpect(jsonPath("$.skills[0].minScore").value(65))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        JsonNode root = json.readTree(body);
        assertThat(root.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("jobId", "title", "status", "skills");
    }

    @Test
    void missingOrWrongKeyIs401() throws Exception {
        Company company = saveCompany("0100000107", CompanyStatus.ACTIVE);
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        String path = "/internal/jobs/" + job.getId() + "/skills";

        mvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_KEY"));
        mvc.perform(get(path).header(KEY, "sai-khoa"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_KEY"));
        mvc.perform(get(path).header("Authorization", "Bearer " + token(HR1, Role.HR)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_SERVICE_KEY"));
    }
}
