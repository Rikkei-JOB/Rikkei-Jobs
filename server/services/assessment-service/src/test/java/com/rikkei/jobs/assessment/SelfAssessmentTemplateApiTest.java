package com.rikkei.jobs.assessment;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.assessment.client.LearningClient;
import com.rikkei.jobs.assessment.client.LearningClient.LearningTarget;
import com.rikkei.jobs.assessment.client.ProfileSkillClient;
import com.rikkei.jobs.assessment.client.ProfileSkillClient.SkillRef;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.entity.SelfAssessment;
import com.rikkei.jobs.assessment.repository.EvaluationCriterionRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử tích hợp cho {@code GET /me/self-assessment/template} (LearningClient, ProfileSkillClient, Clock được mock). */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg02_m3_template;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureMockMvc
class SelfAssessmentTemplateApiTest {

    private static final String URL = "/me/self-assessment/template";
    private static final UUID DEFAULT_ID = UUID.fromString("a1000000-0000-0000-0000-000000000002");
    private static final UUID FRONTEND_ID = UUID.fromString("a1000000-0000-0000-0000-000000000003");
    private static final UUID FULLSTACK_ID = UUID.fromString("a1000000-0000-0000-0000-000000000005");
    private static final UUID JAVA_BACKEND_ID = UUID.fromString("a1000000-0000-0000-0000-000000000001");

    private static final List<String> ALL_CODES = List.of(
            "OOP", "DSA", "SQL", "COMMUNICATION", "TEAMWORK", "HTML_CSS", "JAVASCRIPT", "REACTJS",
            "CLEAN_CODE", "GIT", "JAVA", "SPRING_BOOT", "REST_API", "TESTING", "AGILE");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired EvaluationTemplateRepository templateRepository;
    @Autowired EvaluationCriterionRepository criterionRepository;
    @Autowired SelfAssessmentRepository selfAssessmentRepository;
    @MockBean LearningClient learningClient;
    @MockBean ProfileSkillClient profileSkillClient;
    @MockBean Clock clock;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(Instant.parse("2026-12-01T00:00:00Z"));
        when(learningClient.currentTarget(anyString())).thenReturn(Optional.empty());
        when(profileSkillClient.listSkills()).thenReturn(catalogue(ALL_CODES, Set.of()));
    }

    @AfterEach
    void cleanUp() {
        selfAssessmentRepository.deleteAll();
    }

    /** Id kỹ năng giả lập cố định theo mã để so khớp tất định. */
    private static UUID skillId(String code) {
        return UUID.nameUUIDFromBytes(("skill:" + code).getBytes(StandardCharsets.UTF_8));
    }

    private static List<SkillRef> catalogue(List<String> codes, Set<String> inactive) {
        return codes.stream()
                .map(c -> new SkillRef(skillId(c), c, "Tên " + c, !inactive.contains(c)))
                .toList();
    }

    private String bearer(UUID userId, Role role) {
        return "Bearer " + jwt.generateJwtToken(userId, role, null);
    }

    private ResultActions callAsCandidate() throws Exception {
        return mvc.perform(get(URL).header("Authorization", bearer(UUID.randomUUID(), Role.CANDIDATE)));
    }

    private void assertSkills(ResultActions result, String... codes) throws Exception {
        result.andExpect(jsonPath("$.skills.length()").value(codes.length));
        for (int i = 0; i < codes.length; i++) {
            result.andExpect(jsonPath("$.skills[" + i + "].code").value(codes[i]))
                    .andExpect(jsonPath("$.skills[" + i + "].skillId").value(skillId(codes[i]).toString()))
                    .andExpect(jsonPath("$.skills[" + i + "].name").value("Tên " + codes[i]))
                    .andExpect(jsonPath("$.skills[" + i + "].description").isNotEmpty());
        }
    }

    @Test
    void noTargetFallsBackToDefaultTemplate() throws Exception {
        ResultActions result = callAsCandidate()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templateId").value(DEFAULT_ID.toString()))
                .andExpect(jsonPath("$.isDefault").value(true))
                .andExpect(jsonPath("$.target").doesNotExist())
                .andExpect(jsonPath("$.nextAllowedAt").value(org.hamcrest.Matchers.nullValue()));
        assertSkills(result, "OOP", "DSA", "SQL", "COMMUNICATION", "TEAMWORK");
    }

    @Test
    void positionTargetPicksMatchingTemplate() throws Exception {
        when(learningClient.currentTarget(anyString())).thenReturn(Optional.of(
                new LearningTarget("POSITION", "Frontend ReactJS Fresher", "FRONTEND_REACT_FRESHER")));
        ResultActions frontend = callAsCandidate()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templateId").value(FRONTEND_ID.toString()))
                .andExpect(jsonPath("$.isDefault").value(false))
                .andExpect(jsonPath("$.target.type").value("POSITION"))
                .andExpect(jsonPath("$.target.name").value("Frontend ReactJS Fresher"));
        assertSkills(frontend, "HTML_CSS", "JAVASCRIPT", "REACTJS", "CLEAN_CODE", "GIT");

        when(learningClient.currentTarget(anyString())).thenReturn(Optional.of(
                new LearningTarget("POSITION", "Fullstack", "FULLSTACK")));
        ResultActions fullstack = callAsCandidate()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templateId").value(FULLSTACK_ID.toString()))
                .andExpect(jsonPath("$.isDefault").value(false));
        assertSkills(fullstack, "JAVA", "SPRING_BOOT", "SQL", "JAVASCRIPT", "REACTJS", "REST_API", "GIT");

        when(learningClient.currentTarget(anyString())).thenReturn(Optional.of(
                new LearningTarget("POSITION", "Java Backend", "JAVA_BACKEND_FRESHER")));
        callAsCandidate()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templateId").value(JAVA_BACKEND_ID.toString()))
                .andExpect(jsonPath("$.isDefault").value(false));
    }

    @Test
    void unknownPositionCodeAndJobTargetFallBackToDefault() throws Exception {
        when(learningClient.currentTarget(anyString())).thenReturn(Optional.of(
                new LearningTarget("POSITION", "Vị trí lạ", "KHONG_TON_TAI")));
        callAsCandidate()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templateId").value(DEFAULT_ID.toString()))
                .andExpect(jsonPath("$.isDefault").value(true));

        when(learningClient.currentTarget(anyString())).thenReturn(Optional.of(
                new LearningTarget("JOB", "Tên JD", null)));
        callAsCandidate()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templateId").value(DEFAULT_ID.toString()))
                .andExpect(jsonPath("$.isDefault").value(true))
                .andExpect(jsonPath("$.target.type").value("JOB"))
                .andExpect(jsonPath("$.target.name").value("Tên JD"));
    }

    @Test
    void duplicateCriteriaForSameSkillAreMerged() throws Exception {
        EvaluationTemplate template = templateRepository.save(new EvaluationTemplate(
                UUID.randomUUID(), "Mẫu trùng kỹ năng", null, EvaluationContext.INTERNSHIP, true, "DUP_TEST"));
        try {
            criterionRepository.save(new EvaluationCriterion(
                    UUID.randomUUID(), template.getId(), "JAVA", "Mô tả A", BigDecimal.ONE, 1));
            criterionRepository.save(new EvaluationCriterion(
                    UUID.randomUUID(), template.getId(), "JAVA", "Mô tả B", BigDecimal.ONE, 2));
            when(learningClient.currentTarget(anyString())).thenReturn(Optional.of(
                    new LearningTarget("POSITION", "Dup", "DUP_TEST")));

            callAsCandidate()
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.templateId").value(template.getId().toString()))
                    .andExpect(jsonPath("$.skills.length()").value(1))
                    .andExpect(jsonPath("$.skills[0].code").value("JAVA"))
                    .andExpect(jsonPath("$.skills[0].description").value("Mô tả A; Mô tả B"));
        } finally {
            criterionRepository.deleteAll(criterionRepository.findByTemplateId(template.getId()));
            templateRepository.deleteById(template.getId());
        }
    }

    @Test
    void unknownOrInactiveSkillsAreDroppedAndEmptyIs404() throws Exception {
        List<String> withoutSql = ALL_CODES.stream().filter(c -> !c.equals("SQL")).toList();
        when(profileSkillClient.listSkills()).thenReturn(catalogue(withoutSql, Set.of("GIT")));
        // mẫu mặc định không có GIT, dùng mẫu Java Backend (JAVA, SPRING_BOOT, SQL, GIT, TEAMWORK)
        when(learningClient.currentTarget(anyString())).thenReturn(Optional.of(
                new LearningTarget("POSITION", "Java Backend", "JAVA_BACKEND_FRESHER")));
        ResultActions result = callAsCandidate().andExpect(status().isOk());
        assertSkills(result, "JAVA", "SPRING_BOOT", "TEAMWORK");

        when(profileSkillClient.listSkills()).thenReturn(List.of());
        callAsCandidate()
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void catalogueUnavailableIs503() throws Exception {
        when(profileSkillClient.listSkills()).thenThrow(new ExternalUnavailableException("profile-service lỗi"));
        callAsCandidate()
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
    }

    @Test
    void defaultTemplateInactiveIs404() throws Exception {
        EvaluationTemplate template = templateRepository.findById(DEFAULT_ID).orElseThrow();
        template.setActive(false);
        templateRepository.save(template);
        try {
            callAsCandidate().andExpect(status().isNotFound());
        } finally {
            template.setActive(true);
            templateRepository.save(template);
        }
    }

    @Test
    void nextAllowedAtReflectsLastSubmission() throws Exception {
        UUID userId = UUID.randomUUID();
        Instant submitted = Instant.parse("2026-12-01T00:00:00Z");
        SelfAssessment sa = new SelfAssessment();
        sa.setUserId(userId);
        sa.setTemplateId(DEFAULT_ID);
        sa.setSubmittedAt(submitted);
        selfAssessmentRepository.save(sa);

        when(clock.instant()).thenReturn(submitted.plus(2, ChronoUnit.DAYS));
        mvc.perform(get(URL).header("Authorization", bearer(userId, Role.CANDIDATE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextAllowedAt").value(submitted.plus(Duration.ofDays(7)).toString()));

        when(clock.instant()).thenReturn(submitted.plus(Duration.ofDays(7)));
        mvc.perform(get(URL).header("Authorization", bearer(userId, Role.CANDIDATE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextAllowedAt").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void onlyCandidateMayCall() throws Exception {
        for (Role role : Arrays.asList(Role.HR, Role.MENTOR, Role.STAFF, Role.ADMIN)) {
            mvc.perform(get(URL).header("Authorization", bearer(UUID.randomUUID(), role)))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }
}
