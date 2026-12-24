package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.client.ProfileEvidenceClient;
import com.rikkei.jobs.learning.client.ProfileSkillClient;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import java.util.ArrayList;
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

/** Kiểm thử tích hợp {@code GET /staff/upskilling/{userId}/learning-path} (DT-04 M3): kho thật trên H2, client ngoài là mock. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class StaffLearningPathApiTest {

    private static final UUID POS_JAVA = UUID.fromString("00000000-0000-0000-0004-000000000001");
    private static final UUID POS_FRONTEND = UUID.fromString("00000000-0000-0000-0004-000000000002");
    private static final UUID SKILL_A = UUID.fromString("00000000-0000-0000-00f3-000000000001");
    private static final UUID SKILL_B = UUID.fromString("00000000-0000-0000-00f3-000000000002");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;

    @MockBean SkillCatalogClient catalogClient;
    @MockBean LmsCourseClient lmsCourseClient;
    @MockBean LmsIdentityClient lmsIdentityClient;
    @MockBean ProfileSkillClient profileSkillClient;
    @MockBean ProfileEvidenceClient profileEvidenceClient;

    private final List<UUID> testUserIds = new ArrayList<>();

    @BeforeEach
    void stubCatalog() {
        Map<UUID, CatalogSkill> catalog = new LinkedHashMap<>();
        catalog.put(SKILL_A, new CatalogSkill(SKILL_A, "ALPHA", "Kỹ năng Alpha"));
        catalog.put(SKILL_B, new CatalogSkill(SKILL_B, "BRAVO", "Kỹ năng Bravo"));
        when(catalogClient.catalog()).thenReturn(catalog);
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : testUserIds) {
            jdbc.update("DELETE FROM learning.learning_path_steps WHERE path_id IN "
                    + "(SELECT id FROM learning.learning_paths WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM learning.learning_paths WHERE user_id = ?", id);
            jdbc.update("DELETE FROM learning.gap_results WHERE user_id = ?", id);
            jdbc.update("DELETE FROM learning.candidate_targets WHERE user_id = ?", id);
            jdbc.update("DELETE FROM learning.enrollments WHERE user_id = ?", id);
        }
        testUserIds.clear();
    }

    @Test
    void staffGetsActivePathWithStepsAndProgress() throws Exception {
        UUID userId = newUser();
        UUID pathId = insertPath(userId, "ACTIVE", POS_JAVA, 40);
        insertStep(pathId, 1, SKILL_A, "C-A", "DONE");
        insertStep(pathId, 2, SKILL_B, "C-B", "TODO");

        callGet(userId, staffToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(pathId.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.target.type").value("POSITION"))
                .andExpect(jsonPath("$.target.name").isNotEmpty())
                .andExpect(jsonPath("$.readiness.atStart").value(40))
                .andExpect(jsonPath("$.steps.length()").value(2))
                .andExpect(jsonPath("$.steps[0].skill.name").value("Kỹ năng Alpha"))
                .andExpect(jsonPath("$.steps[0].status").value("DONE"))
                .andExpect(jsonPath("$.steps[1].status").value("TODO"))
                .andExpect(jsonPath("$.progress.done").value(1))
                .andExpect(jsonPath("$.progress.total").value(2))
                .andExpect(jsonPath("$.progress.percent").value(50))
                .andExpect(jsonPath("$.uncovered.length()").value(0))
                .andExpect(jsonPath("$.radar").doesNotExist())
                .andExpect(jsonPath("$.synced").doesNotExist());
    }

    @Test
    void readinessCurrentFromSnapshot() throws Exception {
        UUID userId = newUser();
        UUID pathId = insertPath(userId, "ACTIVE", POS_JAVA, 40);
        insertStep(pathId, 1, SKILL_A, "C-A", "TODO");
        insertCandidateTarget(userId, POS_JAVA);
        // 1 trên 2 dòng đạt (gap = 0) -> 50
        insertGap(userId, POS_JAVA, SKILL_A, "0.00");
        insertGap(userId, POS_JAVA, SKILL_B, "20.00");

        callGet(userId, staffToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readiness.atStart").value(40))
                .andExpect(jsonPath("$.readiness.current").value(50));
    }

    @Test
    void readinessCurrentNullWithoutSnapshot() throws Exception {
        UUID userId = newUser();
        UUID pathId = insertPath(userId, "ACTIVE", POS_JAVA, 40);
        insertStep(pathId, 1, SKILL_A, "C-A", "TODO");
        insertCandidateTarget(userId, POS_JAVA);

        callGet(userId, staffToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readiness.atStart").value(40))
                .andExpect(jsonPath("$.readiness.current").doesNotExist());
    }

    @Test
    void returns404WhenNoPath() throws Exception {
        UUID userId = newUser();

        callGet(userId, staffToken())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Ứng viên chưa có lộ trình học"));
    }

    @Test
    void returns404WhenOnlyArchivedPath() throws Exception {
        UUID userId = newUser();
        UUID pathId = insertPath(userId, "ARCHIVED", POS_JAVA, 40);
        insertStep(pathId, 1, SKILL_A, "C-A", "TODO");

        callGet(userId, staffToken())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Ứng viên chưa có lộ trình học"));
    }

    @Test
    void isReadOnly() throws Exception {
        UUID userId = newUser();
        // Lộ trình hướng tới vị trí Java nhưng mục tiêu hiện hành đã lệch sang Frontend: xem không được lưu trữ nó.
        UUID pathId = insertPath(userId, "ACTIVE", POS_JAVA, 40);
        insertStep(pathId, 1, SKILL_A, "C-A", "DOING");
        insertStep(pathId, 2, SKILL_B, "C-B", "TODO");
        insertCandidateTarget(userId, POS_FRONTEND);
        insertEnrollment(userId, "C-A", SKILL_A, "COMPLETED", 100);
        insertEnrollment(userId, "C-B", SKILL_B, "IN_PROGRESS", 30);

        List<Long> countsBefore = tableCounts();
        List<Map<String, Object>> pathsBefore = pathRows(userId);
        List<Map<String, Object>> stepsBefore = stepRows(userId);
        List<Map<String, Object>> enrollmentsBefore = enrollmentRows(userId);

        callGet(userId, staffToken()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.readiness.current").doesNotExist());

        assertThat(tableCounts()).isEqualTo(countsBefore);
        assertThat(pathRows(userId)).isEqualTo(pathsBefore);
        assertThat(stepRows(userId)).isEqualTo(stepsBefore);
        assertThat(enrollmentRows(userId)).isEqualTo(enrollmentsBefore);
        // Ghi danh COMPLETED vẫn nguyên, lộ trình lệch mục tiêu vẫn ACTIVE, bước DOING không bị đổi.
        assertThat(enrollmentRows(userId)).anyMatch(r -> "COMPLETED".equals(r.get("STATUS")));
        assertThat(pathRows(userId).get(0).get("STATUS")).isEqualTo("ACTIVE");
        assertThat(stepRows(userId).get(0).get("STATUS")).isEqualTo("DOING");
    }

    @Test
    void doesNotCallExternalClients() throws Exception {
        UUID userId = newUser();
        UUID pathId = insertPath(userId, "ACTIVE", POS_JAVA, 40);
        insertStep(pathId, 1, SKILL_A, "C-A", "TODO");

        callGet(userId, staffToken()).andExpect(status().isOk());

        verifyNoInteractions(lmsCourseClient, lmsIdentityClient, profileSkillClient, profileEvidenceClient);
    }

    @Test
    void hrForbidden403() throws Exception {
        UUID userId = newUser();
        callGet(userId, jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void candidateForbidden403() throws Exception {
        UUID userId = newUser();
        UUID pathId = insertPath(userId, "ACTIVE", POS_JAVA, 40);
        insertStep(pathId, 1, SKILL_A, "C-A", "TODO");

        // Kể cả khi userId là chính ứng viên đó.
        callGet(userId, jwt.generateJwtToken(userId, Role.CANDIDATE, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void adminForbidden403() throws Exception {
        UUID userId = newUser();
        callGet(userId, jwt.generateJwtToken(UUID.randomUUID(), Role.ADMIN, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void noTokenUnauthorized401() throws Exception {
        mvc.perform(get("/staff/upskilling/{userId}/learning-path", UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void invalidUserId400() throws Exception {
        mvc.perform(get("/staff/upskilling/{userId}/learning-path", "khong-phai-uuid")
                        .header("Authorization", "Bearer " + staffToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void exportAndSummaryStillRoutedWithPathVariableEndpoint() throws Exception {
        String auth = "Bearer " + staffToken();

        mvc.perform(get("/staff/upskilling/export").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .exists("X-Export-Rows"));
        mvc.perform(get("/staff/upskilling/summary").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.learningCount").exists());
    }

    // ---- Hỗ trợ ----

    private ResultActions callGet(UUID userId, String token) throws Exception {
        return mvc.perform(get("/staff/upskilling/{userId}/learning-path", userId)
                .header("Authorization", "Bearer " + token));
    }

    private String staffToken() {
        return jwt.generateJwtToken(UUID.randomUUID(), Role.STAFF, null);
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        testUserIds.add(id);
        return id;
    }

    private UUID insertPath(UUID userId, String status, UUID positionId, int readinessAtStart) {
        UUID id = UUID.randomUUID();
        boolean active = "ACTIVE".equals(status);
        jdbc.update("INSERT INTO learning.learning_paths (id, user_id, target_type, target_id, readiness_at_start, "
                        + "status, created_at, archived_at, active_user_id) "
                        + "VALUES (?, ?, 'POSITION', ?, ?, ?, CURRENT_TIMESTAMP, "
                        + (active ? "NULL" : "CURRENT_TIMESTAMP") + ", ?)",
                id, userId, positionId, readinessAtStart, status, active ? userId : null);
        return id;
    }

    private void insertStep(UUID pathId, int order, UUID skillId, String courseId, String status) {
        jdbc.update("INSERT INTO learning.learning_path_steps (path_id, step_order, skill_id, lms_course_id, "
                        + "mandatory, status, done_at) VALUES (?, ?, ?, ?, TRUE, ?, "
                        + ("DONE".equals(status) ? "CURRENT_TIMESTAMP" : "NULL") + ")",
                pathId, order, skillId, courseId, status);
    }

    private void insertCandidateTarget(UUID userId, UUID positionId) {
        jdbc.update("INSERT INTO learning.candidate_targets (user_id, position_id, job_id, chosen_at) "
                + "VALUES (?, ?, NULL, CURRENT_TIMESTAMP)", userId, positionId);
    }

    private void insertGap(UUID userId, UUID positionId, UUID skillId, String gap) {
        jdbc.update("INSERT INTO learning.gap_results (user_id, target_type, target_id, skill_id, mandatory, "
                + "required, \"current\", gap, computed_at) VALUES (?, 'POSITION', ?, ?, TRUE, 70, 50.00, ?, "
                + "CURRENT_TIMESTAMP)", userId, positionId, skillId, new java.math.BigDecimal(gap));
    }

    private void insertEnrollment(UUID userId, String courseId, UUID skillId, String status, int progress) {
        jdbc.update("INSERT INTO learning.enrollments (id, user_id, lms_course_id, skill_id, status, progress, "
                + "enrolled_at) VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), userId, courseId, skillId, status, progress);
    }

    private List<Long> tableCounts() {
        List<Long> counts = new ArrayList<>();
        for (String table : List.of("learning_paths", "learning_path_steps", "enrollments")) {
            counts.add(jdbc.queryForObject("SELECT COUNT(*) FROM learning." + table, Long.class));
        }
        return counts;
    }

    private List<Map<String, Object>> pathRows(UUID userId) {
        return jdbc.queryForList("SELECT id, status, target_id, archived_at, active_user_id "
                + "FROM learning.learning_paths WHERE user_id = ? ORDER BY id", userId);
    }

    private List<Map<String, Object>> stepRows(UUID userId) {
        return jdbc.queryForList("SELECT s.step_order, s.status, s.done_at FROM learning.learning_path_steps s "
                + "JOIN learning.learning_paths p ON p.id = s.path_id WHERE p.user_id = ? ORDER BY s.step_order",
                userId);
    }

    private List<Map<String, Object>> enrollmentRows(UUID userId) {
        return jdbc.queryForList("SELECT lms_course_id, status, progress, completed_at, evidence_synced_at "
                + "FROM learning.enrollments WHERE user_id = ? ORDER BY lms_course_id", userId);
    }
}
