package com.rikkei.jobs.learning;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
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

/** Kiểm thử tích hợp hai endpoint {@code GET /staff/upskilling} và {@code GET /staff/upskilling/summary} (DT-04 M2). */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class UpskillingApiTest {

    private static final UUID POS_JAVA = UUID.fromString("00000000-0000-0000-0004-000000000001");
    private static final UUID POS_FRONTEND = UUID.fromString("00000000-0000-0000-0004-000000000002");

    private static final UUID S_ALPHA = UUID.fromString("00000000-0000-0000-00f1-000000000001");
    private static final UUID S_ZULU = UUID.fromString("00000000-0000-0000-00f1-000000000002");
    private static final UUID S_BRAVO = UUID.fromString("00000000-0000-0000-00f1-000000000003");
    private static final UUID S_STALE = UUID.fromString("00000000-0000-0000-00f1-000000000004");

    private static final UUID U_AN = UUID.fromString("00000000-0000-0000-00f2-000000000001");
    private static final UUID U_BINH = UUID.fromString("00000000-0000-0000-00f2-000000000002");
    private static final UUID U_CHI = UUID.fromString("00000000-0000-0000-00f2-000000000003");
    private static final UUID U_DUNG = UUID.fromString("00000000-0000-0000-00f2-000000000004");
    private static final UUID U_EM = UUID.fromString("00000000-0000-0000-00f2-000000000005");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;

    @MockBean SkillCatalogClient skillCatalogClient;

    @BeforeEach
    void seed() {
        // Các bảng này dùng chung H2 trong cùng JVM: dọn sạch trước để tổng hợp toàn cục khớp dữ liệu của test.
        cleanAll();
        Map<UUID, CatalogSkill> catalog = new LinkedHashMap<>();
        catalog.put(S_ALPHA, new CatalogSkill(S_ALPHA, "ALPHA", "Kỹ năng Alpha"));
        catalog.put(S_ZULU, new CatalogSkill(S_ZULU, "ZULU", "Zulu"));
        catalog.put(S_BRAVO, new CatalogSkill(S_BRAVO, "BRAVO", "Bravo"));
        catalog.put(S_STALE, new CatalogSkill(S_STALE, "STALE", "Kỹ năng cũ"));
        when(skillCatalogClient.catalog()).thenReturn(catalog);

        // Lớp A: An, Binh, Dung (Dung chưa có mục tiêu). Lớp B: Chi, Em.
        cohort(U_AN, "An", "CLASS-A", "Java Course");
        cohort(U_BINH, "Binh", "CLASS-A", "Java Course");
        cohort(U_CHI, "Chi", "CLASS-B", "React Course");
        cohort(U_DUNG, "Dung", "CLASS-A", "Java Course");
        cohort(U_EM, "Em", "CLASS-B", "React Course");

        // An vừa có ghi danh đang học vừa có ghi danh đã xong.
        enrollment(U_AN, "LMS-C-JAVA-02", S_ALPHA, "IN_PROGRESS");
        enrollment(U_AN, "LMS-C-GIT-01", S_ZULU, "COMPLETED");
        enrollment(U_BINH, "LMS-C-JAVA-02", S_ALPHA, "ENROLLED");
        enrollment(U_CHI, "LMS-C-REACT-01", S_BRAVO, "COMPLETED");
        enrollment(U_DUNG, "LMS-C-SQL-01", S_BRAVO, "ENROLLED");
        enrollment(U_EM, "LMS-C-REACT-01", S_BRAVO, "IN_PROGRESS");

        target(U_AN, POS_JAVA);
        target(U_BINH, POS_JAVA);
        target(U_CHI, POS_FRONTEND);
        // Em đã đổi sang mục tiêu Frontend, chỉ còn ảnh chụp cũ của mục tiêu Java.
        target(U_EM, POS_FRONTEND);

        gap(U_AN, POS_JAVA, S_ALPHA, "30.00");
        gap(U_AN, POS_JAVA, S_ZULU, "10.00");
        gap(U_AN, POS_JAVA, S_BRAVO, "0.00");
        gap(U_BINH, POS_JAVA, S_ALPHA, "20.00");
        gap(U_BINH, POS_JAVA, S_ZULU, "0.00");
        gap(U_CHI, POS_FRONTEND, S_ALPHA, "0.00");
        gap(U_CHI, POS_FRONTEND, S_BRAVO, "5.00");
        gap(U_EM, POS_JAVA, S_STALE, "40.00");
        gap(U_EM, POS_JAVA, S_ALPHA, "25.00");
    }

    @AfterEach
    void cleanUp() {
        cleanAll();
    }

    @Test
    void staffListsCandidates() throws Exception {
        list("").andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.items", hasSize(5)))
                .andExpect(jsonPath("$.items[*].candidate.fullName", contains("An", "Binh", "Chi", "Dung", "Em")))
                .andExpect(jsonPath("$.items[0].classCode").value("CLASS-A"))
                .andExpect(jsonPath("$.items[0].courseName").value("Java Course"))
                .andExpect(jsonPath("$.items[0].target.id").value(POS_JAVA.toString()))
                .andExpect(jsonPath("$.items[0].target.name").value("Java Backend Fresher"))
                .andExpect(jsonPath("$.items[0].readiness").value(33))
                .andExpect(jsonPath("$.items[0].missingSkills[*].name", contains("Kỹ năng Alpha", "Zulu")))
                .andExpect(jsonPath("$.items[0].enrollments", hasSize(2)));
    }

    @Test
    void filterByClassCodeReturnsOnlyThatClass() throws Exception {
        list("?classCode=class-a").andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[*].candidate.userId",
                        containsInAnyOrder(U_AN.toString(), U_BINH.toString(), U_DUNG.toString())));
    }

    @Test
    void filterByCourseName() throws Exception {
        list("?courseName=React Course").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].candidate.userId",
                        containsInAnyOrder(U_CHI.toString(), U_EM.toString())));
    }

    @Test
    void filterByStatusKeepsAllEnrollmentsOfMatchedUser() throws Exception {
        list("?status=COMPLETED").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].candidate.userId",
                        containsInAnyOrder(U_AN.toString(), U_CHI.toString())))
                // An khớp vì có ghi danh COMPLETED nhưng vẫn phải hiện cả ghi danh đang học.
                .andExpect(jsonPath("$.items[0].enrollments", hasSize(2)))
                .andExpect(jsonPath("$.items[0].enrollments[*].status", containsInAnyOrder("IN_PROGRESS", "COMPLETED")));
    }

    @Test
    void filterBySkillIdMatchesOnlyMissingAtCurrentTarget() throws Exception {
        // Alpha: An và Binh đang thiếu; Chi có gap = 0; Em chỉ có ảnh chụp của mục tiêu cũ.
        list("?skillId=" + S_ALPHA).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].candidate.userId",
                        containsInAnyOrder(U_AN.toString(), U_BINH.toString())));
        list("?skillId=" + S_STALE).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.items", empty()));
    }

    @Test
    void candidateWithoutTargetStillListed() throws Exception {
        list("?classCode=CLASS-A").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[2].candidate.userId").value(U_DUNG.toString()))
                .andExpect(jsonPath("$.items[2].target").value(nullValue()))
                .andExpect(jsonPath("$.items[2].readiness").value(nullValue()))
                .andExpect(jsonPath("$.items[2].missingSkills", empty()));
        // Em có mục tiêu hiện hành nhưng chỉ có ảnh chụp cũ: cũng không có readiness hay kỹ năng thiếu.
        list("?classCode=CLASS-B").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[1].candidate.userId").value(U_EM.toString()))
                .andExpect(jsonPath("$.items[1].readiness").value(nullValue()))
                .andExpect(jsonPath("$.items[1].missingSkills", empty()));
    }

    @Test
    void paginationReturnsTotalAndPage() throws Exception {
        list("?page=2&size=2").andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.items[*].candidate.fullName", contains("Chi", "Dung")));
        list("?page=3&size=2").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].candidate.fullName", contains("Em")));
    }

    @Test
    void rejectsStatusUnknown400() throws Exception {
        list("?status=DONE").andExpect(status().isBadRequest());
    }

    @Test
    void rejectsSkillIdMalformed400() throws Exception {
        list("?skillId=khong-phai-uuid").andExpect(status().isBadRequest());
    }

    @Test
    void rejectsSizeOver100With400() throws Exception {
        list("?size=101").andExpect(status().isBadRequest());
    }

    @Test
    void rejectsPageZero400() throws Exception {
        list("?page=0").andExpect(status().isBadRequest());
    }

    @Test
    void hrForbidden403() throws Exception {
        mvc.perform(get("/staff/upskilling").header("Authorization", "Bearer " + token(Role.HR, UUID.randomUUID())))
                .andExpect(status().isForbidden());
        mvc.perform(get("/staff/upskilling/summary").header("Authorization", "Bearer " + token(Role.HR, UUID.randomUUID())))
                .andExpect(status().isForbidden());
    }

    @Test
    void candidateForbidden403() throws Exception {
        mvc.perform(get("/staff/upskilling").header("Authorization", "Bearer " + token(Role.CANDIDATE, null)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/staff/upskilling/summary").header("Authorization", "Bearer " + token(Role.CANDIDATE, null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminForbidden403() throws Exception {
        mvc.perform(get("/staff/upskilling").header("Authorization", "Bearer " + token(Role.ADMIN, null)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/staff/upskilling/summary").header("Authorization", "Bearer " + token(Role.ADMIN, null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void noTokenUnauthorized401() throws Exception {
        mvc.perform(get("/staff/upskilling")).andExpect(status().isUnauthorized());
        mvc.perform(get("/staff/upskilling/summary")).andExpect(status().isUnauthorized());
    }

    @Test
    void summaryCountsMatchSeed() throws Exception {
        // Đang học: An, Binh, Dung, Em (có ghi danh chưa xong). Đã xong: chỉ Chi (mọi ghi danh COMPLETED).
        summary().andExpect(status().isOk())
                .andExpect(jsonPath("$.learningCount").value(4))
                .andExpect(jsonPath("$.completedCount").value(1));
    }

    @Test
    void summaryTop5MatchesSeedAndTieBreaksByName() throws Exception {
        // Alpha: An + Binh (Em chỉ có ảnh chụp cũ nên không tính). Bravo và Zulu cùng 1 ứng viên: xếp theo tên.
        summary().andExpect(status().isOk())
                .andExpect(jsonPath("$.topMissingSkills", hasSize(3)))
                .andExpect(jsonPath("$.topMissingSkills[*].name", contains("Kỹ năng Alpha", "Bravo", "Zulu")))
                .andExpect(jsonPath("$.topMissingSkills[0].skillId").value(S_ALPHA.toString()))
                .andExpect(jsonPath("$.topMissingSkills[0].candidateCount").value(2))
                .andExpect(jsonPath("$.topMissingSkills[1].candidateCount").value(1))
                .andExpect(jsonPath("$.topMissingSkills[2].candidateCount").value(1));
    }

    @Test
    void catalogDownReturns503() throws Exception {
        when(skillCatalogClient.catalog()).thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));
        list("").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
        summary().andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
    }

    // ---- Hàm hỗ trợ ----

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get("/staff/upskilling" + query)
                .header("Authorization", "Bearer " + token(Role.STAFF, null)));
    }

    private ResultActions summary() throws Exception {
        return mvc.perform(get("/staff/upskilling/summary")
                .header("Authorization", "Bearer " + token(Role.STAFF, null)));
    }

    private String token(Role role, UUID companyId) {
        return jwt.generateJwtToken(UUID.randomUUID(), role, companyId);
    }

    private void cleanAll() {
        jdbc.update("DELETE FROM learning.gap_results");
        jdbc.update("DELETE FROM learning.enrollments");
        jdbc.update("DELETE FROM learning.candidate_targets");
        jdbc.update("DELETE FROM learning.candidate_cohorts");
    }

    private void cohort(UUID userId, String fullName, String classCode, String courseName) {
        jdbc.update("INSERT INTO learning.candidate_cohorts (user_id, full_name, class_code, course_name, synced_at)"
                + " VALUES (?, ?, ?, ?, ?)", userId, fullName, classCode, courseName, OffsetDateTime.now());
    }

    private void enrollment(UUID userId, String lmsCourseId, UUID skillId, String status) {
        jdbc.update("INSERT INTO learning.enrollments (id, user_id, lms_course_id, skill_id, status, progress, enrolled_at)"
                + " VALUES (?, ?, ?, ?, ?, 0, ?)",
                UUID.randomUUID(), userId, lmsCourseId, skillId, status, OffsetDateTime.now());
    }

    private void target(UUID userId, UUID positionId) {
        jdbc.update("INSERT INTO learning.candidate_targets (user_id, position_id, job_id, chosen_at) VALUES (?, ?, NULL, ?)",
                userId, positionId, OffsetDateTime.now());
    }

    private void gap(UUID userId, UUID positionId, UUID skillId, String gap) {
        jdbc.update("INSERT INTO learning.gap_results (user_id, target_type, target_id, skill_id, mandatory, required,"
                + " \"current\", gap, computed_at) VALUES (?, 'POSITION', ?, ?, TRUE, 60, 0, ?, ?)",
                userId, positionId, skillId, new java.math.BigDecimal(gap), OffsetDateTime.now());
    }
}
