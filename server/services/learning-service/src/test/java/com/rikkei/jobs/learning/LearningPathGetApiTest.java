package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.CourseEvidenceResult;
import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsEnrollment;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.client.ProfileEvidenceClient;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapDetail;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.RadarSkillResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import com.rikkei.jobs.learning.util.GapPriority;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử tích hợp {@code GET /me/learning-path}: kho thật và seed V4 trên H2, các client ngoài và phân tích khoảng thiếu là mock. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class LearningPathGetApiTest {

    private static final UUID JAVA = skill(1);
    private static final UUID REST_API = skill(5);
    private static final UUID DOCKER = skill(11);
    private static final UUID OOP = skill(13);
    private static final UUID TESTING = skill(15);
    private static final UUID GIT = skill(16);

    private static final String JAVA_COURSE = "LMS-C-JAVA-02";
    private static final String LMS_USER = "lms-sv-001";

    private static final TargetResponse TARGET =
            new TargetResponse(TargetType.POSITION, UUID.fromString("00000000-0000-0000-0004-000000000001"), "Java Backend Fresher");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired EnrollmentRepository enrollmentRepository;
    @Autowired JdbcTemplate jdbc;

    @MockBean GapAnalysisService gapService;
    @MockBean LmsCourseClient lmsClient;
    @MockBean LmsIdentityClient identityClient;
    @MockBean ProfileEvidenceClient evidenceClient;
    @MockBean SkillCatalogClient catalogClient;

    private final List<UUID> testUserIds = new ArrayList<>();
    private final Map<UUID, String> tokens = new HashMap<>();

    @BeforeEach
    void stubClients() {
        when(lmsClient.courses()).thenReturn(List.of(
                course("LMS-C-JAVA-02", "Java nâng cao"),
                course("LMS-C-SPRING-01", "Spring Boot từ cơ bản"),
                course("LMS-C-DOCKER-01", "Docker căn bản")));
        when(identityClient.lmsUserId(any())).thenReturn(LMS_USER);
        when(evidenceClient.write(any(), any())).thenReturn(new CourseEvidenceResult("x", null));
        when(catalogClient.catalog()).thenReturn(catalog());
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : testUserIds) {
            jdbc.update("DELETE FROM learning.learning_path_steps WHERE path_id IN "
                    + "(SELECT id FROM learning.learning_paths WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM learning.learning_paths WHERE user_id = ?", id);
            jdbc.update("DELETE FROM learning.candidate_targets WHERE user_id = ?", id);
            enrollmentRepository.deleteAll(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(id));
        }
    }

    @Test
    void getWithoutPathIs404() throws Exception {
        UUID userId = newCandidateId();

        callGet(userId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LEARNING_PATH_NOT_FOUND"));
        verifyNoInteractions(lmsClient, identityClient);
    }

    @Test
    void getAfterTargetChangeIs404() throws Exception {
        UUID userId = createPath();
        // Đổi mục tiêu thẳng DB, không qua móc của PUT /me/target.
        UUID otherPosition = UUID.fromString("00000000-0000-0000-0004-000000000002");
        jdbc.update("INSERT INTO learning.candidate_targets (user_id, position_id, job_id, chosen_at) "
                + "VALUES (?, ?, NULL, CURRENT_TIMESTAMP)", userId, otherPosition);

        callGet(userId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LEARNING_PATH_NOT_FOUND"));

        assertThat(jdbc.queryForObject("SELECT status FROM learning.learning_paths WHERE user_id = ?",
                String.class, userId)).isEqualTo("ARCHIVED");
    }

    @Test
    void getAfterPostShowsTodoAndZeroPercentAndAllRadarSkills() throws Exception {
        UUID userId = createPath();

        callGet(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.target.name").value("Java Backend Fresher"))
                .andExpect(jsonPath("$.steps.length()").value(3))
                .andExpect(jsonPath("$.steps[0].status").value("TODO"))
                .andExpect(jsonPath("$.steps[1].status").value("TODO"))
                .andExpect(jsonPath("$.steps[2].status").value("TODO"))
                .andExpect(jsonPath("$.progress.done").value(0))
                .andExpect(jsonPath("$.progress.total").value(3))
                .andExpect(jsonPath("$.progress.percent").value(0))
                .andExpect(jsonPath("$.readiness.atStart").value(40))
                .andExpect(jsonPath("$.readiness.current").value(40))
                .andExpect(jsonPath("$.synced").value(true))
                .andExpect(jsonPath("$.uncovered.length()").value(2))
                .andExpect(jsonPath("$.radar.length()").value(6))
                .andExpect(jsonPath("$.radar[0].skill.code").value("JAVA"))
                .andExpect(jsonPath("$.radar[0].current").value(40.0))
                .andExpect(jsonPath("$.radar[0].required").value(70))
                // Kỹ năng đã đạt (gap = 0) vẫn có trong radar, đủ cả hai lớp current và required.
                .andExpect(jsonPath("$.radar[5].skill.code").value("GIT"))
                .andExpect(jsonPath("$.radar[5].current").value(80.0))
                .andExpect(jsonPath("$.radar[5].required").value(60));
    }

    @Test
    void completingCourseInLmsMakesStepDoneAndPercentUp() throws Exception {
        UUID userId = createPath();
        saveEnrollment(userId, JAVA_COURSE, JAVA, EnrollmentStatus.ENROLLED, 0);
        when(lmsClient.enrollments(LMS_USER)).thenReturn(List.of(remote(JAVA_COURSE, "COMPLETED", 100, "8")));

        callGet(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].status").value("DONE"))
                .andExpect(jsonPath("$.steps[0].doneAt").isNotEmpty())
                .andExpect(jsonPath("$.steps[1].status").value("TODO"))
                .andExpect(jsonPath("$.progress.done").value(1))
                .andExpect(jsonPath("$.progress.total").value(3))
                .andExpect(jsonPath("$.progress.percent").value(33))
                .andExpect(jsonPath("$.synced").value(true));
    }

    @Test
    void refreshEndpointAlsoCompletesStepWithoutGet() throws Exception {
        UUID userId = createPath();
        saveEnrollment(userId, JAVA_COURSE, JAVA, EnrollmentStatus.ENROLLED, 0);
        when(lmsClient.enrollments(LMS_USER)).thenReturn(List.of(remote(JAVA_COURSE, "COMPLETED", 100, "8")));

        mvc.perform(post("/me/enrollments/refresh").header("Authorization", "Bearer " + candidateToken(userId)))
                .andExpect(status().isOk());

        assertThat(stepStatus(userId, 1)).isEqualTo("DONE");
    }

    @Test
    void reconcileHealsWhenHookWasSkipped() throws Exception {
        UUID userId = createPath();
        // Ghi danh đã COMPLETED sẵn trong DB (như khi móc cập nhật bị bỏ lỡ); LMS không trả gì.
        saveEnrollment(userId, JAVA_COURSE, JAVA, EnrollmentStatus.COMPLETED, 100);
        when(lmsClient.enrollments(LMS_USER)).thenReturn(List.of());

        callGet(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].status").value("DONE"))
                .andExpect(jsonPath("$.progress.done").value(1))
                .andExpect(jsonPath("$.synced").value(true));
    }

    @Test
    void lmsDownStillReturns200WithSyncedFalse() throws Exception {
        UUID userId = createPath();
        saveEnrollment(userId, JAVA_COURSE, JAVA, EnrollmentStatus.ENROLLED, 0);
        when(lmsClient.enrollments(LMS_USER)).thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        callGet(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.synced").value(false))
                .andExpect(jsonPath("$.steps.length()").value(3))
                .andExpect(jsonPath("$.steps[0].status").value("DOING"))
                .andExpect(jsonPath("$.progress.done").value(0))
                .andExpect(jsonPath("$.radar.length()").value(6));
    }

    @Test
    void profileDownReturnsNullCurrentAndRadarButSteps() throws Exception {
        UUID userId = createPath();
        when(gapService.analyzeDetailed(any(), any()))
                .thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        callGet(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readiness.atStart").value(40))
                .andExpect(jsonPath("$.readiness.current").doesNotExist())
                .andExpect(jsonPath("$.radar").doesNotExist())
                .andExpect(jsonPath("$.steps.length()").value(3))
                .andExpect(jsonPath("$.steps[0].skill.code").value("JAVA"))
                .andExpect(jsonPath("$.progress.total").value(3));
    }

    @Test
    void unexpectedProfileErrorStillReturnsSteps() throws Exception {
        UUID userId = createPath();
        when(gapService.analyzeDetailed(any(), any()))
                .thenThrow(new IllegalStateException("lỗi không lường trước"));

        callGet(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readiness.current").doesNotExist())
                .andExpect(jsonPath("$.radar").doesNotExist())
                .andExpect(jsonPath("$.steps.length()").value(3));
    }

    @Test
    void doneStepDoesNotRegress() throws Exception {
        UUID userId = createPath();
        Enrollment e = saveEnrollment(userId, JAVA_COURSE, JAVA, EnrollmentStatus.COMPLETED, 100);
        when(lmsClient.enrollments(LMS_USER)).thenReturn(List.of());

        callGet(userId).andExpect(jsonPath("$.steps[0].status").value("DONE"));

        // Ghi danh bị đưa về trạng thái thấp hơn thì bước đã DONE vẫn giữ nguyên.
        e.setStatus(EnrollmentStatus.IN_PROGRESS);
        e.setProgress(30);
        e.setCompletedAt(null);
        enrollmentRepository.save(e);

        callGet(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].status").value("DONE"))
                .andExpect(jsonPath("$.progress.done").value(1));
    }

    @Test
    void otherCandidateCannotSeeMyPath() throws Exception {
        UUID owner = createPath();
        UUID other = newCandidateId();

        callGet(owner).andExpect(status().isOk());
        callGet(other)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LEARNING_PATH_NOT_FOUND"));
    }

    @Test
    void hrTokenIs403() throws Exception {
        String token = jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID());

        mvc.perform(get("/me/learning-path").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void noTokenIs401() throws Exception {
        mvc.perform(get("/me/learning-path"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    // ---- Hỗ trợ ----

    private static UUID skill(int n) {
        return UUID.fromString(String.format("00000000-0000-0000-0001-%012d", n));
    }

    private static LmsCourse course(String id, String name) {
        return new LmsCourse(id, name, List.of(), "BEGINNER");
    }

    private static SkillRefResponse ref(UUID id, String code) {
        return new SkillRefResponse(id, code, "Tên " + code);
    }

    private static GapItemResponse item(UUID skillId, String code, boolean mandatory, String current, int required) {
        BigDecimal cur = new BigDecimal(current);
        return new GapItemResponse(ref(skillId, code), mandatory, required, cur,
                BigDecimal.valueOf(required).subtract(cur).setScale(2), GapPriority.HIGH);
    }

    private static Map<UUID, CatalogSkill> catalog() {
        Map<UUID, CatalogSkill> m = new LinkedHashMap<>();
        m.put(JAVA, new CatalogSkill(JAVA, "JAVA", "Tên JAVA"));
        m.put(REST_API, new CatalogSkill(REST_API, "REST_API", "Tên REST_API"));
        m.put(DOCKER, new CatalogSkill(DOCKER, "DOCKER", "Tên DOCKER"));
        m.put(OOP, new CatalogSkill(OOP, "OOP", "Tên OOP"));
        m.put(TESTING, new CatalogSkill(TESTING, "TESTING", "Tên TESTING"));
        m.put(GIT, new CatalogSkill(GIT, "GIT", "Tên GIT"));
        return m;
    }

    private static GapAnalysisResponse fullAnalysis() {
        return new GapAnalysisResponse(TARGET, 40, List.of(
                item(JAVA, "JAVA", true, "40.00", 70),
                item(OOP, "OOP", true, "0.00", 30),
                item(REST_API, "REST_API", false, "20.00", 70),
                item(TESTING, "TESTING", false, "0.00", 50),
                item(DOCKER, "DOCKER", false, "50.00", 70)));
    }

    private static List<RadarSkillResponse> fullRadar() {
        return List.of(
                new RadarSkillResponse(ref(JAVA, "JAVA"), new BigDecimal("40.00"), 70),
                new RadarSkillResponse(ref(OOP, "OOP"), new BigDecimal("0.00"), 30),
                new RadarSkillResponse(ref(REST_API, "REST_API"), new BigDecimal("20.00"), 70),
                new RadarSkillResponse(ref(TESTING, "TESTING"), new BigDecimal("0.00"), 50),
                new RadarSkillResponse(ref(DOCKER, "DOCKER"), new BigDecimal("50.00"), 70),
                new RadarSkillResponse(ref(GIT, "GIT"), new BigDecimal("80.00"), 60));
    }

    /** Tạo ứng viên rồi dựng lộ trình C2 x Java Backend Fresher (3 bước) qua POST của M1. */
    private UUID createPath() throws Exception {
        UUID userId = newCandidateId();
        String auth = "Bearer " + candidateToken(userId);
        when(gapService.analyze(userId, auth, null)).thenReturn(fullAnalysis());
        when(gapService.analyzeDetailed(userId, auth))
                .thenReturn(new GapDetail(fullAnalysis(), fullRadar(), catalog()));
        mvc.perform(post("/me/learning-path").header("Authorization", auth))
                .andExpect(status().isCreated());
        return userId;
    }

    private String stepStatus(UUID userId, int order) {
        return jdbc.queryForObject("SELECT s.status FROM learning.learning_path_steps s "
                + "JOIN learning.learning_paths p ON p.id = s.path_id WHERE p.user_id = ? AND s.step_order = ?",
                String.class, userId, order);
    }

    private Enrollment saveEnrollment(UUID userId, String courseId, UUID skillId, EnrollmentStatus status, int progress) {
        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setLmsCourseId(courseId);
        e.setSkillId(skillId);
        e.setStatus(status);
        e.setProgress(progress);
        e.setEnrolledAt(Instant.now());
        if (status == EnrollmentStatus.COMPLETED) {
            e.setCompletedAt(Instant.now());
        }
        return enrollmentRepository.save(e);
    }

    private static LmsEnrollment remote(String courseId, String status, int progress, String score) {
        return new LmsEnrollment(LMS_USER, courseId, progress, score == null ? null : new BigDecimal(score),
                status, Instant.now());
    }

    private ResultActions callGet(UUID userId) throws Exception {
        return mvc.perform(get("/me/learning-path").header("Authorization", "Bearer " + candidateToken(userId)));
    }

    private UUID newCandidateId() {
        UUID id = UUID.randomUUID();
        testUserIds.add(id);
        return id;
    }

    /** Token được nhớ theo người dùng để chuỗi header khớp tuyệt đối giữa lúc giả lập và lúc gọi. */
    private String candidateToken(UUID userId) {
        return tokens.computeIfAbsent(userId, id -> jwt.generateJwtToken(id, Role.CANDIDATE, null));
    }
}
