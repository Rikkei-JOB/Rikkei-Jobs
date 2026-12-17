package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Kiểm thử tích hợp cho API {@code POST /evaluations} và {@code GET /evaluations/{id}}. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:assessment_evaluations_create;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureMockMvc
class EvaluationCreateApiTest {
    @org.springframework.boot.test.mock.mockito.MockBean
    com.rikkei.jobs.assessment.service.InternshipEvaluationAccess internshipAccess;

    private static final String TEMPLATE_INTERNSHIP = "a1000000-0000-0000-0000-000000000001";
    private static final String CRITERION_JAVA = "b1000000-0000-0000-0000-000000000001";
    private static final String CRITERION_SPRING = "b1000000-0000-0000-0000-000000000002";
    private static final String CRITERION_OTHER_TEMPLATE = "b2000000-0000-0000-0000-000000000001";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper objectMapper;
    @Autowired EvaluationRepository evaluationRepository;
    @Autowired EvaluationTemplateRepository templateRepository;

    @AfterEach
    void cleanUp() {
        evaluationRepository.deleteAll();
    }

    private String bearer(UUID userId, Role role) {
        return "Bearer " + jwt.generateJwtToken(userId, role, null);
    }

    private String bearer(Role role) {
        return bearer(UUID.randomUUID(), role);
    }

    @Test
    void createEvaluation_validRequest_returns201AndGetMatches() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID batchId = UUID.randomUUID();
        UUID spoofedMentorId = UUID.randomUUID();

        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "mentorId": "%s",
                  "context": "INTERNSHIP",
                  "batchId": "%s",
                  "overallComment": "Ứng viên nắm vững nền tảng Java",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 90,
                      "comment": "Cấu trúc Spring Boot tốt"
                    },
                    {
                      "criterionId": "%s",
                      "score": 85,
                      "comment": "Viết mã Java sạch"
                    }
                  ]
                }
                """.formatted(
                TEMPLATE_INTERNSHIP,
                candidateId,
                spoofedMentorId,
                batchId,
                CRITERION_SPRING,
                CRITERION_JAVA);

        MvcResult createResult = mvc.perform(post("/evaluations")
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.templateId").value(TEMPLATE_INTERNSHIP))
                .andExpect(jsonPath("$.userId").value(candidateId.toString()))
                .andExpect(jsonPath("$.mentorId").value(mentorId.toString()))
                .andExpect(jsonPath("$.context").value("INTERNSHIP"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.overallComment").value("Ứng viên nắm vững nền tảng Java"))
                .andExpect(jsonPath("$.submittedAt").value(nullValue()))
                .andExpect(jsonPath("$.scores.length()").value(2))
                .andExpect(jsonPath("$.scores[0].criterionId").value(CRITERION_JAVA))
                .andExpect(jsonPath("$.scores[0].skillCode").value("JAVA"))
                .andExpect(jsonPath("$.scores[0].description").value("Nắm vững Java và viết mã đúng, rõ ràng"))
                .andExpect(jsonPath("$.scores[0].score").value(85))
                .andExpect(jsonPath("$.scores[0].comment").value("Viết mã Java sạch"))
                .andExpect(jsonPath("$.scores[0].weight", closeTo(1.0, 1e-9)))
                .andExpect(jsonPath("$.scores[1].criterionId").value(CRITERION_SPRING))
                .andExpect(jsonPath("$.scores[1].skillCode").value("SPRING_BOOT"))
                .andExpect(jsonPath("$.scores[1].score").value(90))
                .andExpect(jsonPath("$.scores[1].comment").value("Cấu trúc Spring Boot tốt"))
                .andExpect(jsonPath("$.scores[1].weight", closeTo(1.0, 1e-9)))
                .andReturn();

        JsonNode createdJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
        UUID evaluationId = UUID.fromString(createdJson.get("id").asText());

        Evaluation persisted = evaluationRepository.findById(evaluationId).orElseThrow();
        assertThat(persisted.getMentorId()).isEqualTo(mentorId);
        assertThat(persisted.getBatchId()).isEqualTo(batchId);
        assertThat(persisted.getCreatedAt()).isNotNull();
        assertThat(persisted.getUpdatedAt()).isNotNull();

        mvc.perform(get("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(evaluationId.toString()))
                .andExpect(jsonPath("$.templateId").value(TEMPLATE_INTERNSHIP))
                .andExpect(jsonPath("$.userId").value(candidateId.toString()))
                .andExpect(jsonPath("$.mentorId").value(mentorId.toString()))
                .andExpect(jsonPath("$.context").value("INTERNSHIP"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.overallComment").value("Ứng viên nắm vững nền tảng Java"))
                .andExpect(jsonPath("$.submittedAt").value(nullValue()))
                .andExpect(jsonPath("$.scores.length()").value(2))
                .andExpect(jsonPath("$.scores[0].criterionId").value(CRITERION_JAVA))
                .andExpect(jsonPath("$.scores[0].score").value(85))
                .andExpect(jsonPath("$.scores[1].criterionId").value(CRITERION_SPRING))
                .andExpect(jsonPath("$.scores[1].score").value(90));
    }

    @Test
    void createEvaluation_withoutScores_returns201DraftWithEmptyScores() throws Exception {
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP"
                }
                """.formatted(TEMPLATE_INTERNSHIP, UUID.randomUUID());

        mvc.perform(post("/evaluations")
                        .header("Authorization", bearer(Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.scores.length()").value(0));
    }

    @Test
    void createEvaluation_score150_returns400ValidationError() throws Exception {
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 150
                    }
                  ]
                }
                """.formatted(TEMPLATE_INTERNSHIP, UUID.randomUUID(), CRITERION_JAVA);

        mvc.perform(post("/evaluations")
                        .header("Authorization", bearer(Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void createEvaluation_negativeScore_returns400ValidationError() throws Exception {
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": -5
                    }
                  ]
                }
                """.formatted(TEMPLATE_INTERNSHIP, UUID.randomUUID(), CRITERION_JAVA);

        mvc.perform(post("/evaluations")
                        .header("Authorization", bearer(Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void createEvaluation_criterionNotBelongingToTemplate_returns400() throws Exception {
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 80
                    }
                  ]
                }
                """.formatted(TEMPLATE_INTERNSHIP, UUID.randomUUID(), CRITERION_OTHER_TEMPLATE);

        mvc.perform(post("/evaluations")
                        .header("Authorization", bearer(Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void createEvaluation_duplicateCriterionInScores_returns400() throws Exception {
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 70
                    },
                    {
                      "criterionId": "%s",
                      "score": 80
                    }
                  ]
                }
                """.formatted(TEMPLATE_INTERNSHIP, UUID.randomUUID(), CRITERION_JAVA, CRITERION_JAVA);

        mvc.perform(post("/evaluations")
                        .header("Authorization", bearer(Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void createEvaluation_contextMismatchWithTemplate_returns400() throws Exception {
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERVIEW"
                }
                """.formatted(TEMPLATE_INTERNSHIP, UUID.randomUUID());

        mvc.perform(post("/evaluations")
                        .header("Authorization", bearer(Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void createEvaluation_selfEvaluation_returns400() throws Exception {
        UUID mentorId = UUID.randomUUID();
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP"
                }
                """.formatted(TEMPLATE_INTERNSHIP, mentorId);

        mvc.perform(post("/evaluations")
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value("Không thể tự đánh giá chính mình"));
    }

    @Test
    void createEvaluation_inactiveInternshipTemplate_returnsConfigurationConflict() throws Exception {
        UUID inactiveId = UUID.randomUUID();
        templateRepository.saveAndFlush(
                new EvaluationTemplate(inactiveId, "Mẫu đã ngừng dùng", null, EvaluationContext.INTERNSHIP, false));
        try {
            String body = """
                    {
                      "templateId": "%s",
                      "userId": "%s",
                      "context": "INTERNSHIP"
                    }
                    """.formatted(inactiveId, UUID.randomUUID());

            mvc.perform(post("/evaluations")
                            .header("Authorization", bearer(Role.MENTOR))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("EVALUATION_TEMPLATE_UNCONFIGURED"));
        } finally {
            templateRepository.deleteById(inactiveId);
        }
    }

    @Test
    void createEvaluation_missingInternshipTemplate_returnsConfigurationConflict() throws Exception {
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP"
                }
                """.formatted(UUID.randomUUID(), UUID.randomUUID());

        mvc.perform(post("/evaluations")
                        .header("Authorization", bearer(Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVALUATION_TEMPLATE_UNCONFIGURED"));
    }

    @Test
    void getEvaluation_otherMentor_returns404() throws Exception {
        UUID mentor1 = UUID.randomUUID();
        UUID mentor2 = UUID.randomUUID();
        UUID evaluationId = createSampleEvaluation(mentor1);

        mvc.perform(get("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentor2, Role.MENTOR)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void getEvaluation_staffAndAdminRoles_return200() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID evaluationId = createSampleEvaluation(mentorId);

        mvc.perform(get("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(Role.STAFF)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(evaluationId.toString()))
                .andExpect(jsonPath("$.mentorId").value(mentorId.toString()));

        mvc.perform(get("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(evaluationId.toString()));
    }

    @Test
    void createEvaluation_candidateAndNonMentorRoles_return403() throws Exception {
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP"
                }
                """.formatted(TEMPLATE_INTERNSHIP, UUID.randomUUID());

        for (Role forbiddenRole : new Role[] {Role.CANDIDATE, Role.HR, Role.STAFF, Role.ADMIN}) {
            mvc.perform(post("/evaluations")
                            .header("Authorization", bearer(forbiddenRole))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void getEvaluation_candidateAndHrRoles_return403() throws Exception {
        UUID evaluationId = createSampleEvaluation(UUID.randomUUID());

        for (Role forbiddenRole : new Role[] {Role.CANDIDATE, Role.HR}) {
            mvc.perform(get("/evaluations/{id}", evaluationId)
                            .header("Authorization", bearer(forbiddenRole)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void endpoints_withoutToken_return401() throws Exception {
        mvc.perform(post("/evaluations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mvc.perform(get("/evaluations/{id}", UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void apiDocs_exposesEvaluationEndpoints() throws Exception {
        mvc.perform(get("/assessment/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/evaluations'].post").exists())
                .andExpect(jsonPath("$.paths['/evaluations/{id}'].get").exists());
    }

    private UUID createSampleEvaluation(UUID mentorId) throws Exception {
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 80
                    }
                  ]
                }
                """.formatted(TEMPLATE_INTERNSHIP, UUID.randomUUID(), CRITERION_JAVA);

        MvcResult result = mvc.perform(post("/evaluations")
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        return UUID.fromString(objectMapper
                .readTree(result.getResponse().getContentAsString())
                .get("id")
                .asText());
    }
}
