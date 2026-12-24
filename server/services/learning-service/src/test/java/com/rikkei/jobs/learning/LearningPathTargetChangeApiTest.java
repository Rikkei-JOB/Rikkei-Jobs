package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.CourseEvidenceResult;
import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.client.ProfileEvidenceClient;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import com.rikkei.jobs.learning.util.GapPriority;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Kiểm thử tích hợp luồng đổi mục tiêu của DT-03: lưu trữ, lịch sử, tạo lại, chọn lại cùng mục tiêu và
 * tranh chấp {@code POST}. Kho thật trên H2; phân tích khoảng thiếu, LMS và profile-service là mock.
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class LearningPathTargetChangeApiTest {

    private static final UUID JAVA = skill(1);
    private static final UUID REST_API = skill(5);
    private static final UUID DOCKER = skill(11);
    private static final UUID REACT = skill(9);

    private static final UUID POS_JAVA = UUID.fromString("00000000-0000-0000-0004-000000000001");
    private static final UUID POS_FRONTEND = UUID.fromString("00000000-0000-0000-0004-000000000002");
    private static final TargetResponse TARGET_JAVA = new TargetResponse(TargetType.POSITION, POS_JAVA, "Java Backend Fresher");
    private static final TargetResponse TARGET_FRONTEND =
            new TargetResponse(TargetType.POSITION, POS_FRONTEND, "Frontend React");

    private static final String LMS_USER = "lms-sv-001";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired EnrollmentRepository enrollmentRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired LearningPathReconciler reconciler;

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
                course("LMS-C-DOCKER-01", "Docker căn bản"),
                course("LMS-C-REACT-01", "React căn bản")));
        when(identityClient.lmsUserId(any())).thenReturn(LMS_USER);
        when(lmsClient.enrollments(LMS_USER)).thenReturn(List.of());
        when(evidenceClient.write(any(), any())).thenReturn(new CourseEvidenceResult("x", null));
        when(catalogClient.catalog()).thenReturn(Map.of());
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
    void changeTargetArchivesOldPathAndGetIs404() throws Exception {
        UUID userId = userWithPath();

        putTarget(userId, POS_FRONTEND).andExpect(status().isOk());

        callGet(userId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LEARNING_PATH_NOT_FOUND"));
        assertThat(count(userId, "ACTIVE")).isZero();
        assertThat(count(userId, "ARCHIVED")).isEqualTo(1);
        Integer archivedOk = jdbc.queryForObject("SELECT COUNT(*) FROM learning.learning_paths WHERE user_id = ? "
                + "AND status = 'ARCHIVED' AND archived_at IS NOT NULL AND active_user_id IS NULL", Integer.class, userId);
        assertThat(archivedOk).isEqualTo(1);
    }

    @Test
    void historyShowsArchivedPathAfterChange() throws Exception {
        UUID userId = userWithPath();
        putTarget(userId, POS_FRONTEND).andExpect(status().isOk());

        callHistory(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].target.name").value("Java Backend Fresher"))
                .andExpect(jsonPath("$.items[0].readinessAtStart").value(40))
                .andExpect(jsonPath("$.items[0].archivedAt").isNotEmpty())
                .andExpect(jsonPath("$.items[0].progress.total").value(3));
    }

    @Test
    void postAfterChangeCreatesNewPath() throws Exception {
        UUID userId = userWithPath();
        putTarget(userId, POS_FRONTEND).andExpect(status().isOk());
        stubGap(userId, TARGET_FRONTEND, 55, item(REACT, "REACT", true, "0.00", 60));

        callPost(userId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.target.name").value("Frontend React"))
                .andExpect(jsonPath("$.readiness.atStart").value(55))
                .andExpect(jsonPath("$.steps.length()").value(1))
                .andExpect(jsonPath("$.steps[0].course.lmsCourseId").value("LMS-C-REACT-01"));

        assertThat(count(userId, "ACTIVE")).isEqualTo(1);
        assertThat(count(userId, "ARCHIVED")).isEqualTo(1);
        callHistory(userId).andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void reselectingSameTargetKeepsPathAndProgress() throws Exception {
        UUID userId = userWithPath();
        saveEnrollment(userId, "LMS-C-JAVA-02", JAVA, EnrollmentStatus.COMPLETED, 100);
        reconciler.reconcile(userId);

        putTarget(userId, POS_JAVA).andExpect(status().isOk());

        callGet(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.steps[0].status").value("DONE"))
                .andExpect(jsonPath("$.progress.done").value(1));
        assertThat(count(userId, "ARCHIVED")).isZero();
    }

    @Test
    void skippedHookIsHealedByNextGet() throws Exception {
        UUID userId = userWithPath();
        // Đổi mục tiêu thẳng DB, bỏ qua móc của PUT /me/target.
        jdbc.update("UPDATE learning.candidate_targets SET position_id = ? WHERE user_id = ?", POS_FRONTEND, userId);

        callGet(userId).andExpect(status().isNotFound());

        assertThat(count(userId, "ARCHIVED")).isEqualTo(1);
    }

    @Test
    void completedPathPostArchivesAndCreates() throws Exception {
        UUID userId = userWithPath();
        saveEnrollment(userId, "LMS-C-JAVA-02", JAVA, EnrollmentStatus.COMPLETED, 100);
        saveEnrollment(userId, "LMS-C-SPRING-01", REST_API, EnrollmentStatus.COMPLETED, 100);
        saveEnrollment(userId, "LMS-C-DOCKER-01", DOCKER, EnrollmentStatus.COMPLETED, 100);
        reconciler.reconcile(userId);

        callPost(userId).andExpect(status().isCreated());

        assertThat(count(userId, "ACTIVE")).isEqualTo(1);
        assertThat(count(userId, "ARCHIVED")).isEqualTo(1);
        callHistory(userId)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].progress.percent").value(100));
    }

    @Test
    void concurrentPostsOneWinsOtherIs409() throws Exception {
        UUID userId = newCandidateId();
        putTarget(userId, POS_JAVA).andExpect(status().isOk());
        stubFullGap(userId);

        List<Integer> codes = twoConcurrentPosts(userId);

        assertThat(codes).containsExactlyInAnyOrder(201, 409);
        assertThat(count(userId, "ACTIVE")).isEqualTo(1);
    }

    @Test
    void concurrentPostsOnCompletedPathOneWins() throws Exception {
        UUID userId = userWithPath();
        saveEnrollment(userId, "LMS-C-JAVA-02", JAVA, EnrollmentStatus.COMPLETED, 100);
        saveEnrollment(userId, "LMS-C-SPRING-01", REST_API, EnrollmentStatus.COMPLETED, 100);
        saveEnrollment(userId, "LMS-C-DOCKER-01", DOCKER, EnrollmentStatus.COMPLETED, 100);
        reconciler.reconcile(userId);

        List<Integer> codes = twoConcurrentPosts(userId);

        // Nếu yêu cầu kia chạy hẳn sau khi lộ trình mới (đã đủ khoá COMPLETED nên sinh ra là 100%) được ghi
        // thì nó là lần POST thứ hai hợp lệ; khi chồng thời gian thì bị 409. Bất biến: luôn đúng một ACTIVE
        // và mỗi lần 201 lưu trữ đúng một lộ trình.
        assertThat(codes).isSubsetOf(201, 409);
        long created = codes.stream().filter(c -> c == 201).count();
        assertThat(created).isGreaterThanOrEqualTo(1);
        assertThat(count(userId, "ACTIVE")).isEqualTo(1);
        assertThat(count(userId, "ARCHIVED")).isEqualTo(created);
    }

    @Test
    void twoCandidatesDoNotAffectEachOther() throws Exception {
        UUID a = userWithPath();
        UUID b = userWithPath();

        putTarget(a, POS_FRONTEND).andExpect(status().isOk());

        assertThat(count(a, "ARCHIVED")).isEqualTo(1);
        assertThat(count(b, "ACTIVE")).isEqualTo(1);
        callGet(b).andExpect(status().isOk());
        callHistory(b).andExpect(jsonPath("$.items.length()").value(0));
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
        stubGap(userId, TARGET_JAVA, 40,
                item(JAVA, "JAVA", true, "40.00", 70),
                item(REST_API, "REST_API", false, "20.00", 70),
                item(DOCKER, "DOCKER", false, "50.00", 70));
    }

    private void stubGap(UUID userId, TargetResponse target, int readiness, GapItemResponse... items) {
        when(gapService.analyze(userId, "Bearer " + candidateToken(userId), null))
                .thenReturn(new GapAnalysisResponse(target, readiness, List.of(items)));
    }

    /** Ứng viên đã chọn mục tiêu Java Backend và đã có lộ trình 3 bước. */
    private UUID userWithPath() throws Exception {
        UUID userId = newCandidateId();
        putTarget(userId, POS_JAVA).andExpect(status().isOk());
        stubFullGap(userId);
        callPost(userId).andExpect(status().isCreated());
        return userId;
    }

    private List<Integer> twoConcurrentPosts(UUID userId) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> task = () -> {
                barrier.await();
                return callPost(userId).andReturn().getResponse().getStatus();
            };
            Future<Integer> first = pool.submit(task);
            Future<Integer> second = pool.submit(task);
            return List.of(first.get(), second.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private int count(UUID userId, String status) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM learning.learning_paths WHERE user_id = ? AND status = ?", Integer.class,
                userId, status);
        return n == null ? 0 : n;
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

    private ResultActions putTarget(UUID userId, UUID positionId) throws Exception {
        return mvc.perform(put("/me/target")
                .header("Authorization", "Bearer " + candidateToken(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"positionId\":\"" + positionId + "\"}"));
    }

    private ResultActions callPost(UUID userId) throws Exception {
        return mvc.perform(post("/me/learning-path").header("Authorization", "Bearer " + candidateToken(userId)));
    }

    private ResultActions callGet(UUID userId) throws Exception {
        return mvc.perform(get("/me/learning-path").header("Authorization", "Bearer " + candidateToken(userId)));
    }

    private ResultActions callHistory(UUID userId) throws Exception {
        return mvc.perform(get("/me/learning-path/history").header("Authorization", "Bearer " + candidateToken(userId)));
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
