package com.rikkei.jobs.assessment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.client.LearningClient;
import com.rikkei.jobs.assessment.client.ProfileSkillClient;
import com.rikkei.jobs.assessment.client.ProfileSkillClient.SelfScoreItem;
import com.rikkei.jobs.assessment.client.ProfileSkillClient.SkillRef;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.entity.SelfAssessment;
import com.rikkei.jobs.assessment.entity.SelfAssessmentScore;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentLockRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentScoreRepository;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử tích hợp cho {@code POST /me/self-assessments} (LearningClient, ProfileSkillClient, Clock được mock). */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg02_m3_submit;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureMockMvc
class SelfAssessmentSubmitApiTest {

    private static final String URL = "/me/self-assessments";
    private static final UUID DEFAULT_ID = UUID.fromString("a1000000-0000-0000-0000-000000000002");
    private static final List<String> DEFAULT_CODES = List.of("OOP", "DSA", "SQL", "COMMUNICATION", "TEAMWORK");
    private static final List<String> ALL_CODES = List.of(
            "OOP", "DSA", "SQL", "COMMUNICATION", "TEAMWORK", "HTML_CSS", "JAVASCRIPT", "REACTJS",
            "CLEAN_CODE", "GIT", "JAVA", "SPRING_BOOT", "REST_API", "TESTING", "AGILE");
    private static final Instant T = Instant.parse("2026-12-01T00:00:00Z");
    private static final Duration SEVEN_DAYS = Duration.ofDays(7);

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper objectMapper;
    @Autowired EvaluationTemplateRepository templateRepository;
    @Autowired SelfAssessmentRepository selfAssessmentRepository;
    @Autowired SelfAssessmentScoreRepository scoreRepository;
    @Autowired SelfAssessmentLockRepository lockRepository;
    @MockBean LearningClient learningClient;
    @MockBean ProfileSkillClient profileSkillClient;
    @MockBean Clock clock;

    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        when(clock.instant()).thenReturn(T);
        when(profileSkillClient.listSkills()).thenReturn(
                ALL_CODES.stream().map(c -> new SkillRef(skillId(c), c, "Tên " + c, true)).toList());
    }

    @AfterEach
    void cleanUp() {
        scoreRepository.deleteAll();
        selfAssessmentRepository.deleteAll();
        lockRepository.deleteAll();
    }

    private static UUID skillId(String code) {
        return UUID.nameUUIDFromBytes(("skill:" + code).getBytes(StandardCharsets.UTF_8));
    }

    private String bearer(UUID uid, Role role) {
        return "Bearer " + jwt.generateJwtToken(uid, role, null);
    }

    private static Map<String, Object> score(UUID skillId, Object score, String note) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("skillId", skillId);
        m.put("score", score);
        if (note != null) {
            m.put("note", note);
        }
        return m;
    }

    private static List<Map<String, Object>> defaultScores() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i < DEFAULT_CODES.size(); i++) {
            String note = i == 0 ? "Đã làm dự án" : i == 1 ? "" : null;
            list.add(score(skillId(DEFAULT_CODES.get(i)), 50 + i * 10, note));
        }
        return list;
    }

    private static Map<String, Object> body(UUID templateId, List<Map<String, Object>> scores) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("templateId", templateId);
        m.put("scores", scores);
        return m;
    }

    private ResultActions submit(UUID uid, Map<String, Object> body) throws Exception {
        return mvc.perform(post(URL)
                .header("Authorization", bearer(uid, Role.CANDIDATE))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private void assertNothingWritten() {
        org.junit.jupiter.api.Assertions.assertEquals(0, selfAssessmentRepository.count());
        org.junit.jupiter.api.Assertions.assertEquals(0, scoreRepository.count());
    }

    @Test
    void submitCreates201AndPushesScoresToProfile() throws Exception {
        String token = bearer(userId, Role.CANDIDATE);
        mvc.perform(post(URL)
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body(DEFAULT_ID, defaultScores()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.templateId").value(DEFAULT_ID.toString()))
                .andExpect(jsonPath("$.submittedAt").value(T.toString()))
                .andExpect(jsonPath("$.nextAllowedAt").value(T.plus(SEVEN_DAYS).toString()));

        List<SelfAssessment> rows = selfAssessmentRepository.findAll();
        org.junit.jupiter.api.Assertions.assertEquals(1, rows.size());
        org.junit.jupiter.api.Assertions.assertEquals(userId, rows.get(0).getUserId());
        List<SelfAssessmentScore> scores = scoreRepository.findByIdAssessmentId(rows.get(0).getId());
        org.junit.jupiter.api.Assertions.assertEquals(5, scores.size());
        SelfAssessmentScore oop = scores.stream()
                .filter(s -> s.getId().getSkillId().equals(skillId("OOP"))).findFirst().orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals("Đã làm dự án", oop.getNote());
        SelfAssessmentScore dsa = scores.stream()
                .filter(s -> s.getId().getSkillId().equals(skillId("DSA"))).findFirst().orElseThrow();
        org.junit.jupiter.api.Assertions.assertNull(dsa.getNote());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SelfScoreItem>> captor = ArgumentCaptor.forClass(List.class);
        verify(profileSkillClient, times(1)).mergeSelfScores(eq(userId), captor.capture(), eq(token));
        List<SelfScoreItem> items = captor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals(5, items.size());
        org.junit.jupiter.api.Assertions.assertTrue(items.contains(new SelfScoreItem(skillId("OOP"), 50)));
        org.junit.jupiter.api.Assertions.assertTrue(items.contains(new SelfScoreItem(skillId("TEAMWORK"), 90)));
    }

    @Test
    void secondSubmitWithinSevenDaysIs409() throws Exception {
        submit(userId, body(DEFAULT_ID, defaultScores())).andExpect(status().isCreated());

        when(clock.instant()).thenReturn(T.plus(Duration.ofDays(3)));
        submit(userId, body(DEFAULT_ID, defaultScores()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SELF_ASSESSMENT_TOO_SOON"))
                .andExpect(jsonPath("$.nextAllowedAt").value(T.plus(SEVEN_DAYS).toString()))
                .andExpect(jsonPath("$.errors.nextAllowedAt").value(T.plus(SEVEN_DAYS).toString()));

        org.junit.jupiter.api.Assertions.assertEquals(1, selfAssessmentRepository.count());
        verify(profileSkillClient, times(1)).mergeSelfScores(any(), anyList(), anyString());
    }

    @Test
    void sevenDayBoundary() throws Exception {
        submit(userId, body(DEFAULT_ID, defaultScores())).andExpect(status().isCreated());

        when(clock.instant()).thenReturn(T.plus(SEVEN_DAYS).minusMillis(1));
        submit(userId, body(DEFAULT_ID, defaultScores())).andExpect(status().isConflict());

        when(clock.instant()).thenReturn(T.plus(SEVEN_DAYS));
        submit(userId, body(DEFAULT_ID, defaultScores())).andExpect(status().isCreated());
        org.junit.jupiter.api.Assertions.assertEquals(2, selfAssessmentRepository.count());
    }

    @Test
    void otherUsersAreNotLimited() throws Exception {
        submit(userId, body(DEFAULT_ID, defaultScores())).andExpect(status().isCreated());
        submit(UUID.randomUUID(), body(DEFAULT_ID, defaultScores())).andExpect(status().isCreated());
        org.junit.jupiter.api.Assertions.assertEquals(2, selfAssessmentRepository.count());
    }

    @Test
    void invalidBodiesReturn400AndWriteNothing() throws Exception {
        // thiếu một kỹ năng
        submit(userId, body(DEFAULT_ID, defaultScores().subList(0, 4)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // thừa một skillId lạ
        List<Map<String, Object>> extra = defaultScores();
        extra.add(score(UUID.randomUUID(), 10, null));
        submit(userId, body(DEFAULT_ID, extra))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // trùng skillId (đủ số lượng nhưng thiếu một kỹ năng)
        List<Map<String, Object>> dup = defaultScores();
        dup.set(4, score(skillId("OOP"), 10, null));
        submit(userId, body(DEFAULT_ID, dup))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // trùng thêm một phần tử (thừa bản sao)
        List<Map<String, Object>> dup2 = defaultScores();
        dup2.add(score(skillId("OOP"), 10, null));
        submit(userId, body(DEFAULT_ID, dup2))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // điểm không hợp lệ
        for (Object bad : new Object[] {-1, 101, 70.5}) {
            List<Map<String, Object>> s = defaultScores();
            s.set(0, score(skillId("OOP"), bad, null));
            submit(userId, body(DEFAULT_ID, s)).andExpect(status().isBadRequest());
        }

        // scores rỗng, templateId null, note quá dài
        submit(userId, body(DEFAULT_ID, List.of())).andExpect(status().isBadRequest());
        submit(userId, body(null, defaultScores())).andExpect(status().isBadRequest());
        List<Map<String, Object>> longNote = defaultScores();
        longNote.set(0, score(skillId("OOP"), 50, "x".repeat(1001)));
        submit(userId, body(DEFAULT_ID, longNote)).andExpect(status().isBadRequest());

        assertNothingWritten();
        verify(profileSkillClient, never()).mergeSelfScores(any(), anyList(), anyString());
    }

    @Test
    void unknownTemplateIs404AndInactiveTemplateIs400() throws Exception {
        submit(userId, body(UUID.randomUUID(), defaultScores()))
                .andExpect(status().isNotFound());

        EvaluationTemplate inactive = templateRepository.save(new EvaluationTemplate(
                UUID.randomUUID(), "Mẫu tắt", null, EvaluationContext.INTERNSHIP, false, "INACTIVE_TEST"));
        try {
            submit(userId, body(inactive.getId(), defaultScores()))
                    .andExpect(status().isBadRequest());
        } finally {
            templateRepository.deleteById(inactive.getId());
        }
        assertNothingWritten();
        verify(profileSkillClient, never()).mergeSelfScores(any(), anyList(), anyString());
    }

    @Test
    void bodyCannotSpoofOwnerOrTimestamps() throws Exception {
        Map<String, Object> body = body(DEFAULT_ID, defaultScores());
        body.put("userId", UUID.randomUUID());
        body.put("submittedAt", "2020-01-01T00:00:00Z");
        body.put("verified", true);
        submit(userId, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.submittedAt").value(T.toString()));

        List<SelfAssessment> rows = selfAssessmentRepository.findAll();
        org.junit.jupiter.api.Assertions.assertEquals(1, rows.size());
        org.junit.jupiter.api.Assertions.assertEquals(userId, rows.get(0).getUserId());
        org.junit.jupiter.api.Assertions.assertEquals(T, rows.get(0).getSubmittedAt());
    }

    @Test
    void profileUnavailableRollsBackAndDoesNotLockUser() throws Exception {
        doThrow(new ExternalUnavailableException("profile-service lỗi"))
                .when(profileSkillClient).mergeSelfScores(any(), anyList(), anyString());
        submit(userId, body(DEFAULT_ID, defaultScores()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
        assertNothingWritten();

        org.mockito.Mockito.doNothing().when(profileSkillClient).mergeSelfScores(any(), anyList(), anyString());
        submit(userId, body(DEFAULT_ID, defaultScores())).andExpect(status().isCreated());
        org.junit.jupiter.api.Assertions.assertEquals(1, selfAssessmentRepository.count());
    }

    @Test
    void profileRejectionRollsBack() throws Exception {
        doThrow(new BadRequestException("profile từ chối"))
                .when(profileSkillClient).mergeSelfScores(any(), anyList(), anyString());
        submit(userId, body(DEFAULT_ID, defaultScores())).andExpect(status().isBadRequest());
        assertNothingWritten();
    }

    @Test
    void concurrentFirstSubmitsLetExactlyOneThrough() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return submit(userId, body(DEFAULT_ID, defaultScores()))
                            .andReturn().getResponse().getStatus();
                }));
            }
            ready.await();
            go.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : futures) {
                statuses.add(f.get());
            }
            org.junit.jupiter.api.Assertions.assertEquals(1, statuses.stream().filter(s -> s == 201).count(), statuses.toString());
            org.junit.jupiter.api.Assertions.assertEquals(1, statuses.stream().filter(s -> s == 409).count(), statuses.toString());
            org.junit.jupiter.api.Assertions.assertEquals(1, selfAssessmentRepository.count());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void onlyCandidateMayCall() throws Exception {
        for (Role role : Arrays.asList(Role.HR, Role.MENTOR, Role.STAFF, Role.ADMIN)) {
            mvc.perform(post(URL)
                            .header("Authorization", bearer(UUID.randomUUID(), role))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body(DEFAULT_ID, defaultScores()))))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body(DEFAULT_ID, defaultScores()))))
                .andExpect(status().isUnauthorized());
    }
}
