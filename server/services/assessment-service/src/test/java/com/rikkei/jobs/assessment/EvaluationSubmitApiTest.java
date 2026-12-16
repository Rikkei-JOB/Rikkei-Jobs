package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.client.MentorSkillRecord;
import com.rikkei.jobs.assessment.client.ProfileEvidenceClient;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Kiểm thử tích hợp cho API {@code POST /evaluations/{id}/submit} (ProfileEvidenceClient được mock). */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:assessment_evaluations_submit;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureMockMvc
class EvaluationSubmitApiTest {
    @org.springframework.boot.test.mock.mockito.MockBean
    com.rikkei.jobs.assessment.service.InternshipEvaluationAccess internshipAccess;

    private static final String TEMPLATE_INTERNSHIP = "a1000000-0000-0000-0000-000000000001";
    private static final String CRITERION_JAVA = "b1000000-0000-0000-0000-000000000001";
    private static final String CRITERION_SPRING = "b1000000-0000-0000-0000-000000000002";
    private static final String CRITERION_SQL = "b1000000-0000-0000-0000-000000000003";
    private static final String CRITERION_GIT = "b1000000-0000-0000-0000-000000000004";
    private static final String CRITERION_TEAMWORK = "b1000000-0000-0000-0000-000000000005";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper objectMapper;
    @Autowired EvaluationRepository evaluationRepository;
    @MockBean ProfileEvidenceClient profileEvidenceClient;

    @AfterEach
    void cleanUp() {
        evaluationRepository.deleteAll();
    }

    private String bearer(UUID userId, Role role) {
        return "Bearer " + jwt.generateJwtToken(userId, role, null);
    }

    @Test
    void submit_allCriteriaScored_returns200PushesEvidenceAndMarksSubmitted() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID id = createDraft(mentorId, candidateId, true);
        String authorization = bearer(mentorId, Role.MENTOR);

        mvc.perform(post("/evaluations/{id}/submit", id).header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.submittedAt").isNotEmpty());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<MentorSkillRecord>> captor = ArgumentCaptor.forClass(List.class);
        verify(profileEvidenceClient, times(1))
                .pushMentorEvidence(eq(candidateId), eq("eval:" + id), captor.capture(), eq(authorization));
        List<MentorSkillRecord> records = captor.getValue();
        assertThat(records).hasSize(5);
        MentorSkillRecord java = records.stream()
                .filter(r -> r.skillCode().equals("JAVA"))
                .findFirst()
                .orElseThrow();
        assertThat(java.sourceRef()).isEqualTo("eval:" + id + ":crit:" + CRITERION_JAVA);
        assertThat(java.score()).isEqualByComparingTo("75");
        assertThat(java.weight()).isEqualByComparingTo("1");
        assertThat(java.recordedAt()).isNotNull();
        assertThat(java.title()).contains("INTERNSHIP");

        Evaluation stored = evaluationRepository.findById(id).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(EvaluationStatus.SUBMITTED);
        assertThat(stored.getSubmittedAt()).isNotNull();
    }

    @Test
    void submit_missingCriterionScore_returns400AndNeverCallsProfile() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID id = createDraft(mentorId, UUID.randomUUID(), false);

        mvc.perform(post("/evaluations/{id}/submit", id).header("Authorization", bearer(mentorId, Role.MENTOR)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors['scores." + CRITERION_SQL + "']").exists());

        verifyNoInteractions(profileEvidenceClient);
        assertThat(evaluationRepository.findById(id).orElseThrow().getStatus()).isEqualTo(EvaluationStatus.DRAFT);
    }

    @Test
    void submit_alreadySubmitted_returns409() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID id = createDraft(mentorId, UUID.randomUUID(), true);
        String authorization = bearer(mentorId, Role.MENTOR);

        mvc.perform(post("/evaluations/{id}/submit", id).header("Authorization", authorization))
                .andExpect(status().isOk());
        mvc.perform(post("/evaluations/{id}/submit", id).header("Authorization", authorization))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        verify(profileEvidenceClient, times(1)).pushMentorEvidence(any(), any(), anyList(), any());
    }

    @Test
    void submit_otherMentor_returns404() throws Exception {
        UUID id = createDraft(UUID.randomUUID(), UUID.randomUUID(), true);

        mvc.perform(post("/evaluations/{id}/submit", id)
                        .header("Authorization", bearer(UUID.randomUUID(), Role.MENTOR)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        verify(profileEvidenceClient, never()).pushMentorEvidence(any(), any(), anyList(), any());
        assertThat(evaluationRepository.findById(id).orElseThrow().getStatus()).isEqualTo(EvaluationStatus.DRAFT);
    }

    @Test
    void submit_profileUnavailable_returns503AndEvaluationStaysDraft() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID id = createDraft(mentorId, UUID.randomUUID(), true);
        doThrow(new ExternalUnavailableException("Hệ thống hồ sơ kỹ năng tạm thời không phản hồi, vui lòng thử lại."))
                .when(profileEvidenceClient)
                .pushMentorEvidence(any(), any(), anyList(), any());

        mvc.perform(post("/evaluations/{id}/submit", id).header("Authorization", bearer(mentorId, Role.MENTOR)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));

        Evaluation stored = evaluationRepository.findById(id).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(EvaluationStatus.DRAFT);
        assertThat(stored.getSubmittedAt()).isNull();
    }

    @Test
    void submit_profileRejectsWith4xx_returns400AndEvaluationStaysDraft() throws Exception {
        UUID mentorId = UUID.randomUUID();
        UUID id = createDraft(mentorId, UUID.randomUUID(), true);
        doThrow(new BadRequestException(
                        "Không ghi được bằng chứng kỹ năng: dữ liệu phiếu không hợp lệ với hồ sơ ứng viên."))
                .when(profileEvidenceClient)
                .pushMentorEvidence(any(), any(), anyList(), any());

        mvc.perform(post("/evaluations/{id}/submit", id).header("Authorization", bearer(mentorId, Role.MENTOR)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        Evaluation stored = evaluationRepository.findById(id).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(EvaluationStatus.DRAFT);
        assertThat(stored.getSubmittedAt()).isNull();
    }

    @Test
    void submit_nonMentorRole_returns403() throws Exception {
        UUID id = createDraft(UUID.randomUUID(), UUID.randomUUID(), true);

        mvc.perform(post("/evaluations/{id}/submit", id).header("Authorization", bearer(UUID.randomUUID(), Role.HR)))
                .andExpect(status().isForbidden());
    }

    private UUID createDraft(UUID mentorId, UUID candidateId, boolean allCriteria) throws Exception {
        String rest = allCriteria
                ? """
                  ,{"criterionId": "%s", "score": 90},
                   {"criterionId": "%s", "score": 85},
                   {"criterionId": "%s", "score": 70}
                  """.formatted(CRITERION_SQL, CRITERION_GIT, CRITERION_TEAMWORK)
                : "";
        String body = """
                {
                  "templateId": "%s",
                  "userId": "%s",
                  "context": "INTERNSHIP",
                  "scores": [
                    {"criterionId": "%s", "score": 75},
                    {"criterionId": "%s", "score": 80}
                    %s
                  ]
                }
                """.formatted(TEMPLATE_INTERNSHIP, candidateId, CRITERION_JAVA, CRITERION_SPRING, rest);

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
