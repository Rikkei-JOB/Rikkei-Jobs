package com.rikkei.jobs.assessment;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** Kiểm thử tích hợp cho API {@code GET /evaluation-templates}. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:assessment_templates;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureMockMvc
class EvaluationTemplateApiTest {

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired EvaluationTemplateRepository templateRepository;

    private String bearer(Role role) {
        return "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), role, null);
    }

    @Test
    void listTemplates_withoutFilter_returnsBothActiveTemplatesWithCriteria() throws Exception {
        mvc.perform(get("/evaluation-templates").header("Authorization", bearer(Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].id").value("a1000000-0000-0000-0000-000000000001"))
                .andExpect(jsonPath("$[0].name").value("Java Backend – Thực tập"))
                .andExpect(jsonPath("$[0].position").value("Java Backend"))
                .andExpect(jsonPath("$[0].context").value("INTERNSHIP"))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[0].criteria.length()").value(5))
                .andExpect(jsonPath("$[0].criteria[*].skillCode",
                        containsInAnyOrder("JAVA", "SPRING_BOOT", "SQL", "GIT", "TEAMWORK")))
                .andExpect(jsonPath("$[0].criteria[0].id").isNotEmpty())
                .andExpect(jsonPath("$[0].criteria[0].description").isNotEmpty())
                .andExpect(jsonPath("$[0].criteria[0].weight", closeTo(1.0, 1e-9)))
                .andExpect(jsonPath("$[1].id").value("a1000000-0000-0000-0000-000000000002"))
                .andExpect(jsonPath("$[1].name").value("Phỏng vấn kỹ thuật chung"))
                .andExpect(jsonPath("$[1].position").value(nullValue()))
                .andExpect(jsonPath("$[1].context").value("INTERVIEW"))
                .andExpect(jsonPath("$[1].active").value(true))
                .andExpect(jsonPath("$[1].criteria.length()").value(5));
    }

    @Test
    void listTemplates_exposesTargetPositionCode() throws Exception {
        mvc.perform(get("/evaluation-templates").header("Authorization", bearer(Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("a1000000-0000-0000-0000-000000000001"))
                .andExpect(jsonPath("$[0].targetPositionCode").value("JAVA_BACKEND_FRESHER"))
                .andExpect(jsonPath("$[1].id").value("a1000000-0000-0000-0000-000000000002"))
                .andExpect(jsonPath("$[1].targetPositionCode").value(nullValue()))
                .andExpect(jsonPath("$[2].id").value("a1000000-0000-0000-0000-000000000003"))
                .andExpect(jsonPath("$[2].targetPositionCode").value("FRONTEND_REACT_FRESHER"));
    }

    @Test
    void listTemplates_adminRole_returnsActiveTemplates() throws Exception {
        mvc.perform(get("/evaluation-templates").header("Authorization", bearer(Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
    }

    @Test
    void listTemplates_filterByContextInternship_returnsOnlyInternshipTemplates() throws Exception {
        mvc.perform(get("/evaluation-templates")
                        .param("context", "INTERNSHIP")
                        .header("Authorization", bearer(Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].id").value("a1000000-0000-0000-0000-000000000001"))
                .andExpect(jsonPath("$[0].context").value("INTERNSHIP"))
                .andExpect(jsonPath("$[0].criteria.length()").value(5));
    }

    @Test
    void listTemplates_filterByPosition_returnsExactMatchingTemplates() throws Exception {
        mvc.perform(get("/evaluation-templates")
                        .param("position", "Java Backend")
                        .header("Authorization", bearer(Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].position").value("Java Backend"))
                .andExpect(jsonPath("$[0].name").value("Java Backend – Thực tập"));

        mvc.perform(get("/evaluation-templates")
                        .param("position", "java backend")
                        .header("Authorization", bearer(Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mvc.perform(get("/evaluation-templates")
                        .param("position", "Frontend")
                        .header("Authorization", bearer(Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void listTemplates_filterByPositionFrontendReactJS_returnsNewTemplate() throws Exception {
        mvc.perform(get("/evaluation-templates")
                        .param("position", "Frontend ReactJS")
                        .header("Authorization", bearer(Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value("a1000000-0000-0000-0000-000000000003"))
                .andExpect(jsonPath("$[0].position").value("Frontend ReactJS"))
                .andExpect(jsonPath("$[0].name").value("Frontend ReactJS – Thực tập"))
                .andExpect(jsonPath("$[0].context").value("INTERNSHIP"))
                .andExpect(jsonPath("$[0].criteria.length()").value(5))
                .andExpect(jsonPath("$[0].criteria[*].skillCode",
                        containsInAnyOrder("HTML_CSS", "JAVASCRIPT", "REACTJS", "CLEAN_CODE", "GIT")));
    }

    @Test
    void listTemplates_emptyQueryParams_returnsAllActiveTemplates() throws Exception {
        mvc.perform(get("/evaluation-templates")
                        .param("position", "")
                        .param("context", "")
                        .header("Authorization", bearer(Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
    }

    @Test
    void listTemplates_inactiveTemplateExists_excludesInactiveTemplate() throws Exception {
        EvaluationTemplate inactive = new EvaluationTemplate(
                UUID.randomUUID(),
                "Mẫu phiếu ngừng dùng",
                "Java Backend",
                EvaluationContext.INTERNSHIP,
                false);
        templateRepository.saveAndFlush(inactive);
        try {
            mvc.perform(get("/evaluation-templates").header("Authorization", bearer(Role.MENTOR)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(5));
        } finally {
            templateRepository.deleteById(inactive.getId());
        }
    }

    @Test
    void listTemplates_invalidContext_returns400() throws Exception {
        mvc.perform(get("/evaluation-templates")
                        .param("context", "INVALID")
                        .header("Authorization", bearer(Role.MENTOR)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void listTemplates_candidateRole_returns403() throws Exception {
        mvc.perform(get("/evaluation-templates").header("Authorization", bearer(Role.CANDIDATE)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void listTemplates_hrAndStaffRoles_return403() throws Exception {
        mvc.perform(get("/evaluation-templates").header("Authorization", bearer(Role.HR)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mvc.perform(get("/evaluation-templates").header("Authorization", bearer(Role.STAFF)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void listTemplates_withoutToken_returns401() throws Exception {
        mvc.perform(get("/evaluation-templates"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void apiDocs_exposesEvaluationTemplatesEndpoint() throws Exception {
        mvc.perform(get("/assessment/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/evaluation-templates'].get").exists());
    }
}
