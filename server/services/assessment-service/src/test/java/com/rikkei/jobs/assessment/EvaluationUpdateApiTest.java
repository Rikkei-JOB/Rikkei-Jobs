package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Kiểm thử tích hợp cho API {@code PUT /evaluations/{id}}. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:assessment_evaluations_update;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureMockMvc
class EvaluationUpdateApiTest {
    @org.springframework.boot.test.mock.mockito.MockBean
    com.rikkei.jobs.assessment.service.InternshipEvaluationAccess internshipAccess;

    private static final String TEMPLATE_INTERNSHIP = "a1000000-0000-0000-0000-000000000001";
    private static final String CRITERION_JAVA = "b1000000-0000-0000-0000-000000000001";
    private static final String CRITERION_SPRING = "b1000000-0000-0000-0000-000000000002";
    private static final String CRITERION_SQL = "b1000000-0000-0000-0000-000000000003";
    private static final String CRITERION_OTHER_TEMPLATE = "b2000000-0000-0000-0000-000000000001";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper objectMapper;
    @Autowired EvaluationRepository evaluationRepository;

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
    void updateEvaluation_draftByOwner_returns200ReplacesAllScoresAndGetMatches() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID evaluationId = createDraftEvaluation(mentorId, candidateId);

        Instant beforeCall = Instant.now();

        String updateBody = """
                {
                  "overallComment": "Đã cập nhật nhận xét sau buổi review cuối kỳ",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 88,
                      "comment": "Thiết kế truy vấn SQL rõ ràng"
                    },
                    {
                      "criterionId": "%s",
                      "score": 92,
                      "comment": "Nắm chắc Java core và xử lý ngoại lệ tốt"
                    }
                  ]
                }
                """.formatted(CRITERION_SQL, CRITERION_JAVA);

        mvc.perform(put("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(evaluationId.toString()))
                .andExpect(jsonPath("$.templateId").value(TEMPLATE_INTERNSHIP))
                .andExpect(jsonPath("$.userId").value(candidateId.toString()))
                .andExpect(jsonPath("$.mentorId").value(mentorId.toString()))
                .andExpect(jsonPath("$.context").value("INTERNSHIP"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.overallComment").value("Đã cập nhật nhận xét sau buổi review cuối kỳ"))
                .andExpect(jsonPath("$.submittedAt").value(nullValue()))
                .andExpect(jsonPath("$.scores.length()").value(2))
                .andExpect(jsonPath("$.scores[0].criterionId").value(CRITERION_JAVA))
                .andExpect(jsonPath("$.scores[0].skillCode").value("JAVA"))
                .andExpect(jsonPath("$.scores[0].score").value(92))
                .andExpect(jsonPath("$.scores[0].comment").value("Nắm chắc Java core và xử lý ngoại lệ tốt"))
                .andExpect(jsonPath("$.scores[0].weight", closeTo(1.0, 1e-9)))
                .andExpect(jsonPath("$.scores[1].criterionId").value(CRITERION_SQL))
                .andExpect(jsonPath("$.scores[1].skillCode").value("SQL"))
                .andExpect(jsonPath("$.scores[1].score").value(88))
                .andExpect(jsonPath("$.scores[1].comment").value("Thiết kế truy vấn SQL rõ ràng"))
                .andExpect(jsonPath("$.scores[1].weight", closeTo(1.0, 1e-9)));

        Evaluation updatedEntity = evaluationRepository.findById(evaluationId).orElseThrow();
        assertThat(updatedEntity.getUpdatedAt()).isAfterOrEqualTo(beforeCall);

        mvc.perform(get("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallComment").value("Đã cập nhật nhận xét sau buổi review cuối kỳ"))
                .andExpect(jsonPath("$.scores.length()").value(2))
                .andExpect(jsonPath("$.scores[0].criterionId").value(CRITERION_JAVA))
                .andExpect(jsonPath("$.scores[0].score").value(92))
                .andExpect(jsonPath("$.scores[1].criterionId").value(CRITERION_SQL))
                .andExpect(jsonPath("$.scores[1].score").value(88));
    }

    @Test
    void updateEvaluation_emptyScoresAndNullComment_clearsPreviousDraftData() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID evaluationId = createDraftEvaluation(mentorId, UUID.randomUUID());

        String updateBody = """
                {
                  "scores": []
                }
                """;

        mvc.perform(put("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallComment").value(nullValue()))
                .andExpect(jsonPath("$.scores.length()").value(0));

        mvc.perform(get("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallComment").value(nullValue()))
                .andExpect(jsonPath("$.scores.length()").value(0));
    }

    @Test
    void updateEvaluation_otherMentor_returns404AndKeepsOriginalData() throws Exception {
        UUID mentor1 = UUID.randomUUID();
        UUID mentor2 = UUID.randomUUID();
        UUID evaluationId = createDraftEvaluation(mentor1, UUID.randomUUID());

        String updateBody = """
                {
                  "overallComment": "Mentor khác cố sửa",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 50
                    }
                  ]
                }
                """.formatted(CRITERION_JAVA);

        mvc.perform(put("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentor2, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Không tìm thấy phiếu đánh giá"));

        mvc.perform(get("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentor1, Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallComment").value("Nhận xét nháp ban đầu"))
                .andExpect(jsonPath("$.scores.length()").value(2));
    }

    @Test
    void updateEvaluation_nonExistentEvaluation_returns404() throws Exception {
        String updateBody = """
                {
                  "overallComment": "Phiếu không tồn tại",
                  "scores": []
                }
                """;

        mvc.perform(put("/evaluations/{id}", UUID.randomUUID())
                        .header("Authorization", bearer(Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Không tìm thấy phiếu đánh giá"));
    }

    @Test
    void updateEvaluation_submittedEvaluation_returns409AndKeepsOriginalData() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID evaluationId = createDraftEvaluation(mentorId, UUID.randomUUID());

        Evaluation evaluation = evaluationRepository.findById(evaluationId).orElseThrow();
        evaluation.setStatus(EvaluationStatus.SUBMITTED);
        evaluation.setSubmittedAt(Instant.now());
        evaluationRepository.saveAndFlush(evaluation);

        String updateBody = """
                {
                  "overallComment": "Cố sửa phiếu đã gửi",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 100
                    }
                  ]
                }
                """.formatted(CRITERION_JAVA);

        mvc.perform(put("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.message").value("Phiếu đã gửi, không thể sửa"));

        mvc.perform(get("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.overallComment").value("Nhận xét nháp ban đầu"))
                .andExpect(jsonPath("$.scores.length()").value(2));
    }

    @Test
    void updateEvaluation_otherMentorOnSubmittedEvaluation_returns404() throws Exception {
        UUID mentor1 = UUID.randomUUID();
        UUID mentor2 = UUID.randomUUID();
        UUID evaluationId = createDraftEvaluation(mentor1, UUID.randomUUID());

        Evaluation evaluation = evaluationRepository.findById(evaluationId).orElseThrow();
        evaluation.setStatus(EvaluationStatus.SUBMITTED);
        evaluation.setSubmittedAt(Instant.now());
        evaluationRepository.saveAndFlush(evaluation);

        String updateBody = """
                {
                  "scores": []
                }
                """;

        mvc.perform(put("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentor2, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Không tìm thấy phiếu đánh giá"));
    }

    @Test
    void updateEvaluation_criterionNotBelongingToTemplate_returns400AndKeepsOriginalScores()
            throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID evaluationId = createDraftEvaluation(mentorId, UUID.randomUUID());

        String updateBody = """
                {
                  "overallComment": "Tiêu chí sai mẫu phiếu",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 85
                    }
                  ]
                }
                """.formatted(CRITERION_OTHER_TEMPLATE);

        mvc.perform(put("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        mvc.perform(get("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallComment").value("Nhận xét nháp ban đầu"))
                .andExpect(jsonPath("$.scores.length()").value(2));
    }

    @Test
    void updateEvaluation_duplicateCriterionInScores_returns400() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID evaluationId = createDraftEvaluation(mentorId, UUID.randomUUID());

        String updateBody = """
                {
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 70
                    },
                    {
                      "criterionId": "%s",
                      "score": 90
                    }
                  ]
                }
                """.formatted(CRITERION_JAVA, CRITERION_JAVA);

        mvc.perform(put("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void updateEvaluation_nullScores_returns400ValidationError() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID evaluationId = createDraftEvaluation(mentorId, UUID.randomUUID());

        String updateBody = """
                {
                  "overallComment": "Thiếu trường scores"
                }
                """;

        mvc.perform(put("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void updateEvaluation_scoreOutOfRange_returns400ValidationError() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID evaluationId = createDraftEvaluation(mentorId, UUID.randomUUID());

        String overMaxBody = """
                {
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 101
                    }
                  ]
                }
                """.formatted(CRITERION_JAVA);

        mvc.perform(put("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(overMaxBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        String negativeBody = """
                {
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": -1
                    }
                  ]
                }
                """.formatted(CRITERION_JAVA);

        mvc.perform(put("/evaluations/{id}", evaluationId)
                        .header("Authorization", bearer(mentorId, Role.MENTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(negativeBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void updateEvaluation_nonMentorRoles_return403() throws Exception {
        UUID evaluationId = createDraftEvaluation(UUID.randomUUID(), UUID.randomUUID());
        String updateBody = """
                {
                  "scores": []
                }
                """;

        for (Role forbiddenRole : new Role[] {Role.CANDIDATE, Role.HR, Role.STAFF, Role.ADMIN}) {
            mvc.perform(put("/evaluations/{id}", evaluationId)
                            .header("Authorization", bearer(forbiddenRole))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateBody))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void updateEvaluation_withoutToken_returns401() throws Exception {
        mvc.perform(put("/evaluations/{id}", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scores\":[]}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void apiDocs_exposesPutEvaluationEndpoint() throws Exception {
        mvc.perform(get("/assessment/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/evaluations/{id}'].put").exists());
    }

    private UUID createDraftEvaluation(UUID mentorId, UUID candidateId) throws Exception {
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP",
                  "overallComment": "Nhận xét nháp ban đầu",
                  "scores": [
                    {
                      "criterionId": "%s",
                      "score": 75,
                      "comment": "Java cơ bản"
                    },
                    {
                      "criterionId": "%s",
                      "score": 80,
                      "comment": "Spring Boot ổn"
                    }
                  ]
                }
                """.formatted(TEMPLATE_INTERNSHIP, candidateId, CRITERION_JAVA, CRITERION_SPRING);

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
