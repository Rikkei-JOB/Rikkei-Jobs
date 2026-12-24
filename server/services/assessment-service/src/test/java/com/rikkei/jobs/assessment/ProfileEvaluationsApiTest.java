package com.rikkei.jobs.assessment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.assessment.client.PublicProfileClient;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationScore;
import com.rikkei.jobs.assessment.entity.EvaluationScoreId;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationScoreRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

/** Kiểm thử tích hợp cho {@code GET /profiles/{userId}/evaluations} (PublicProfileClient được mock). */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:assessment_profile_evaluations;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureMockMvc
class ProfileEvaluationsApiTest {

    private static final UUID TEMPLATE_INTERNSHIP = UUID.fromString("a1000000-0000-0000-0000-000000000001");
    private static final UUID CRITERION_JAVA = UUID.fromString("b1000000-0000-0000-0000-000000000001");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired EvaluationRepository evaluationRepository;
    @Autowired EvaluationScoreRepository scoreRepository;
    @MockBean PublicProfileClient publicProfileClient;

    @AfterEach
    void cleanUp() {
        evaluationRepository.deleteAll();
    }

    private String bearer(UUID userId, Role role) {
        return "Bearer " + jwt.generateJwtToken(userId, role, null);
    }

    private UUID persist(UUID candidateId, EvaluationStatus status, String comment) {
        Evaluation e = new Evaluation();
        e.setTemplateId(TEMPLATE_INTERNSHIP);
        e.setUserId(candidateId);
        e.setMentorId(UUID.randomUUID());
        e.setContext(EvaluationContext.INTERNSHIP);
        e.setStatus(status);
        e.setOverallComment(comment);
        if (status == EvaluationStatus.SUBMITTED) {
            e.setSubmittedAt(Instant.now());
        }
        Evaluation saved = evaluationRepository.save(e);
        scoreRepository.save(new EvaluationScore(new EvaluationScoreId(saved.getId(), CRITERION_JAVA), 80, "Tốt"));
        return saved.getId();
    }

    @Test
    void candidateViewsOwnSubmittedOnly() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID submitted = persist(candidateId, EvaluationStatus.SUBMITTED, "Đã gửi");
        persist(candidateId, EvaluationStatus.DRAFT, "Nháp");

        mvc.perform(get("/profiles/{id}/evaluations", candidateId)
                        .header("Authorization", bearer(candidateId, Role.CANDIDATE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].evaluationId").value(submitted.toString()))
                .andExpect(jsonPath("$[0].overallComment").value("Đã gửi"))
                .andExpect(jsonPath("$[0].templateName").isNotEmpty())
                .andExpect(jsonPath("$[0].scores.length()").value(1))
                .andExpect(jsonPath("$[0].scores[0].skillCode").value("JAVA"))
                .andExpect(jsonPath("$[0].scores[0].score").value(80))
                .andExpect(jsonPath("$[0].scores[0].comment").value("Tốt"));

        verifyNoInteractions(publicProfileClient);
    }

    @Test
    void hrWithPublicProfile_returns200() throws Exception {
        UUID candidateId = UUID.randomUUID();
        persist(candidateId, EvaluationStatus.SUBMITTED, "Đã gửi");
        String auth = bearer(UUID.randomUUID(), Role.HR);
        when(publicProfileClient.isPublic(eq(candidateId), any())).thenReturn(true);

        mvc.perform(get("/profiles/{id}/evaluations", candidateId).header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        verify(publicProfileClient).isPublic(candidateId, auth);
    }

    @Test
    void hrWithNonPublicProfile_returns404() throws Exception {
        UUID candidateId = UUID.randomUUID();
        persist(candidateId, EvaluationStatus.SUBMITTED, "Đã gửi");
        when(publicProfileClient.isPublic(eq(candidateId), any())).thenReturn(false);

        mvc.perform(get("/profiles/{id}/evaluations", candidateId)
                        .header("Authorization", bearer(UUID.randomUUID(), Role.HR)))
                .andExpect(status().isNotFound());
    }

    @Test
    void hrWhenProfileUnavailable_returns503() throws Exception {
        UUID candidateId = UUID.randomUUID();
        when(publicProfileClient.isPublic(eq(candidateId), any()))
                .thenThrow(new ExternalUnavailableException("Hệ thống hồ sơ tạm thời không phản hồi"));

        mvc.perform(get("/profiles/{id}/evaluations", candidateId)
                        .header("Authorization", bearer(UUID.randomUUID(), Role.HR)))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void staffAndAdminView_returns200() throws Exception {
        UUID candidateId = UUID.randomUUID();
        persist(candidateId, EvaluationStatus.SUBMITTED, "Đã gửi");

        for (Role role : new Role[] {Role.STAFF, Role.ADMIN}) {
            mvc.perform(get("/profiles/{id}/evaluations", candidateId)
                            .header("Authorization", bearer(UUID.randomUUID(), role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1));
        }
    }

    @Test
    void otherCandidate_returns404() throws Exception {
        UUID candidateId = UUID.randomUUID();
        persist(candidateId, EvaluationStatus.SUBMITTED, "Đã gửi");

        mvc.perform(get("/profiles/{id}/evaluations", candidateId)
                        .header("Authorization", bearer(UUID.randomUUID(), Role.CANDIDATE)))
                .andExpect(status().isNotFound());
    }

    @Test
    void mentorForbidden_returns403() throws Exception {
        mvc.perform(get("/profiles/{id}/evaluations", UUID.randomUUID())
                        .header("Authorization", bearer(UUID.randomUUID(), Role.MENTOR)))
                .andExpect(status().isForbidden());
    }

    @Test
    void candidateWithNoSubmitted_returnsEmptyArray() throws Exception {
        UUID candidateId = UUID.randomUUID();

        mvc.perform(get("/profiles/{id}/evaluations", candidateId)
                        .header("Authorization", bearer(candidateId, Role.CANDIDATE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }
}
