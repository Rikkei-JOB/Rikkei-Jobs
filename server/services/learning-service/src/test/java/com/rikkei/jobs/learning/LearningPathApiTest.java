package com.rikkei.jobs.learning;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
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

/** Kiểm thử tích hợp {@code POST /me/learning-path}: kho thật và seed V4 trên H2, phân tích khoảng thiếu và LMS là mock. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class LearningPathApiTest {

    private static final UUID JAVA = skill(1);
    private static final UUID REST_API = skill(5);
    private static final UUID DOCKER = skill(11);
    private static final UUID OOP = skill(13);
    private static final UUID TESTING = skill(15);

    private static final TargetResponse TARGET =
            new TargetResponse(TargetType.POSITION, UUID.fromString("00000000-0000-0000-0004-000000000001"), "Java Backend Fresher");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired EnrollmentRepository enrollmentRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.rikkei.jobs.learning.service.LearningPathReconciler reconciler;

    @MockBean GapAnalysisService gapService;
    @MockBean LmsCourseClient lmsClient;

    private final List<UUID> testUserIds = new ArrayList<>();
    private final Map<UUID, String> tokens = new HashMap<>();

    @BeforeEach
    void stubLms() {
        when(lmsClient.courses()).thenReturn(List.of(
                course("LMS-C-JAVA-02", "Java nâng cao"),
                course("LMS-C-SPRING-01", "Spring Boot từ cơ bản"),
                course("LMS-C-DOCKER-01", "Docker căn bản")));
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : testUserIds) {
            jdbc.update("DELETE FROM learning.learning_path_steps WHERE path_id IN "
                    + "(SELECT id FROM learning.learning_paths WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM learning.learning_paths WHERE user_id = ?", id);
            enrollmentRepository.deleteAll(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(id));
        }
    }

    @Test
    void c2JavaBackendFresherTaoLoTrinhDayDu() throws Exception {
        UUID userId = newCandidateId();
        stubFullGap(userId);

        call(userId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.target.name").value("Java Backend Fresher"))
                .andExpect(jsonPath("$.steps.length()").value(3))
                .andExpect(jsonPath("$.steps[0].order").value(1))
                .andExpect(jsonPath("$.steps[0].skill.code").value("JAVA"))
                .andExpect(jsonPath("$.steps[0].course.lmsCourseId").value("LMS-C-JAVA-02"))
                .andExpect(jsonPath("$.steps[0].mandatory").value(true))
                .andExpect(jsonPath("$.steps[0].status").value("TODO"))
                .andExpect(jsonPath("$.steps[1].order").value(2))
                .andExpect(jsonPath("$.steps[1].skill.code").value("REST_API"))
                .andExpect(jsonPath("$.steps[1].course.lmsCourseId").value("LMS-C-SPRING-01"))
                .andExpect(jsonPath("$.steps[2].order").value(3))
                .andExpect(jsonPath("$.steps[2].skill.code").value("DOCKER"))
                .andExpect(jsonPath("$.steps[2].course.lmsCourseId").value("LMS-C-DOCKER-01"))
                .andExpect(jsonPath("$.uncovered.length()").value(2))
                .andExpect(jsonPath("$.uncovered[0].skill.code").value("OOP"))
                .andExpect(jsonPath("$.uncovered[0].reason").value("SHARED_COURSE"))
                .andExpect(jsonPath("$.uncovered[1].skill.code").value("TESTING"))
                .andExpect(jsonPath("$.uncovered[1].reason").value("NO_COURSE"))
                .andExpect(jsonPath("$.progress.done").value(0))
                .andExpect(jsonPath("$.progress.total").value(3))
                .andExpect(jsonPath("$.progress.percent").value(0))
                .andExpect(jsonPath("$.readiness.atStart").value(40))
                .andExpect(jsonPath("$.readiness.current").value(40));
    }

    @Test
    void initialStatusesFollowExistingEnrollments() throws Exception {
        UUID userId = newCandidateId();
        saveEnrollment(userId, "LMS-C-JAVA-02", JAVA, EnrollmentStatus.COMPLETED, 100);
        saveEnrollment(userId, "LMS-C-SPRING-01", REST_API, EnrollmentStatus.IN_PROGRESS, 40);
        stubFullGap(userId);

        call(userId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.steps[0].status").value("DONE"))
                .andExpect(jsonPath("$.steps[0].doneAt").isNotEmpty())
                .andExpect(jsonPath("$.steps[1].status").value("DOING"))
                .andExpect(jsonPath("$.steps[2].status").value("TODO"))
                .andExpect(jsonPath("$.progress.done").value(1))
                .andExpect(jsonPath("$.progress.total").value(3));
    }

    @Test
    void secondPostIs409LearningPathActive() throws Exception {
        UUID userId = newCandidateId();
        stubFullGap(userId);

        call(userId).andExpect(status().isCreated());
        call(userId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEARNING_PATH_ACTIVE"));
    }

    @Test
    void incompletePathSecondPostIs409() throws Exception {
        UUID userId = newCandidateId();
        stubFullGap(userId);

        call(userId).andExpect(status().isCreated());
        call(userId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEARNING_PATH_ACTIVE"));
        org.junit.jupiter.api.Assertions.assertEquals(1, pathCount(userId));
    }

    @Test
    void completedPathIsArchivedAndNewPathCreated() throws Exception {
        UUID userId = newCandidateId();
        stubFullGap(userId);
        call(userId).andExpect(status().isCreated());
        completeAllSteps(userId);

        call(userId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.steps.length()").value(3));

        org.junit.jupiter.api.Assertions.assertEquals(1, pathCountByStatus(userId, "ACTIVE"));
        org.junit.jupiter.api.Assertions.assertEquals(1, pathCountByStatus(userId, "ARCHIVED"));
        Integer archivedWithoutKey = jdbc.queryForObject("SELECT COUNT(*) FROM learning.learning_paths "
                + "WHERE user_id = ? AND status = 'ARCHIVED' AND active_user_id IS NULL AND archived_at IS NOT NULL",
                Integer.class, userId);
        org.junit.jupiter.api.Assertions.assertEquals(1, archivedWithoutKey);
    }

    @Test
    void completedPathButNoRemainingGapKeepsOldActive() throws Exception {
        UUID userId = newCandidateId();
        stubFullGap(userId);
        call(userId).andExpect(status().isCreated());
        completeAllSteps(userId);
        stubGap(userId);

        call(userId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_LEARNING_STEPS"));

        org.junit.jupiter.api.Assertions.assertEquals(1, pathCountByStatus(userId, "ACTIVE"));
        org.junit.jupiter.api.Assertions.assertEquals(0, pathCountByStatus(userId, "ARCHIVED"));
    }

    @Test
    void emptyGapIs409NoLearningSteps() throws Exception {
        UUID userId = newCandidateId();
        stubGap(userId);

        call(userId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_LEARNING_STEPS"));
        org.junit.jupiter.api.Assertions.assertEquals(0, pathCount(userId));
    }

    @Test
    void noMatchingCoursesIs409NoLearningSteps() throws Exception {
        UUID userId = newCandidateId();
        stubGap(userId, item(TESTING, "TESTING", true, "0.00", 50));

        call(userId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_LEARNING_STEPS"));
        org.junit.jupiter.api.Assertions.assertEquals(0, pathCount(userId));
    }

    @Test
    void targetNotSetIs404() throws Exception {
        UUID userId = newCandidateId();
        when(gapService.analyze(any(), any(), any())).thenThrow(new LearningException(LearningErrorCode.TARGET_NOT_SET));

        call(userId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TARGET_NOT_SET"));
    }

    @Test
    void lmsFailureIs503AndWritesNothing() throws Exception {
        UUID userId = newCandidateId();
        stubFullGap(userId);
        when(lmsClient.courses()).thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        call(userId)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
        org.junit.jupiter.api.Assertions.assertEquals(0, pathCount(userId));
    }

    @Test
    void hrTokenIs403() throws Exception {
        String token = jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID());

        mvc.perform(post("/me/learning-path").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(gapService);
    }

    @Test
    void noTokenIs401() throws Exception {
        mvc.perform(post("/me/learning-path"))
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

    private static GapItemResponse item(UUID skillId, String code, boolean mandatory, String current, int required) {
        BigDecimal cur = new BigDecimal(current);
        return new GapItemResponse(
                new SkillRefResponse(skillId, code, "Tên " + code),
                mandatory,
                required,
                cur,
                BigDecimal.valueOf(required).subtract(cur).setScale(2),
                GapPriority.HIGH);
    }

    private void stubFullGap(UUID userId) {
        stubGap(userId,
                item(JAVA, "JAVA", true, "40.00", 70),
                item(OOP, "OOP", true, "0.00", 30),
                item(REST_API, "REST_API", false, "20.00", 70),
                item(TESTING, "TESTING", false, "0.00", 50),
                item(DOCKER, "DOCKER", false, "50.00", 70));
    }

    private void stubGap(UUID userId, GapItemResponse... items) {
        when(gapService.analyze(userId, "Bearer " + candidateToken(userId), null))
                .thenReturn(new GapAnalysisResponse(TARGET, 40, List.of(items)));
    }

    private int pathCount(UUID userId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM learning.learning_paths WHERE user_id = ?", Integer.class, userId);
        return n == null ? 0 : n;
    }

    private int pathCountByStatus(UUID userId, String status) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM learning.learning_paths WHERE user_id = ? AND status = ?", Integer.class,
                userId, status);
        return n == null ? 0 : n;
    }

    /** Hoàn thành mọi bước: chèn ghi danh COMPLETED cho cả ba khoá của lộ trình rồi đối chiếu. */
    private void completeAllSteps(UUID userId) {
        saveEnrollment(userId, "LMS-C-JAVA-02", JAVA, EnrollmentStatus.COMPLETED, 100);
        saveEnrollment(userId, "LMS-C-SPRING-01", REST_API, EnrollmentStatus.COMPLETED, 100);
        saveEnrollment(userId, "LMS-C-DOCKER-01", DOCKER, EnrollmentStatus.COMPLETED, 100);
        reconciler.reconcile(userId);
    }

    private void saveEnrollment(UUID userId, String courseId, UUID skillId, EnrollmentStatus status, int progress) {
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
        enrollmentRepository.save(e);
    }

    private ResultActions call(UUID userId) throws Exception {
        return mvc.perform(post("/me/learning-path").header("Authorization", "Bearer " + candidateToken(userId)));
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
