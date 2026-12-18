package com.rikkei.jobs.learning;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.client.ProfileEvidenceClient;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử tích hợp {@code GET /me/learning-path/history}: kho thật trên H2, các client ngoài là mock. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class LearningPathHistoryApiTest {

    private static final UUID POSITION = UUID.fromString("00000000-0000-0000-0004-000000000001");
    private static final UUID SKILL = UUID.fromString("00000000-0000-0000-0001-000000000001");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;

    @MockBean GapAnalysisService gapService;
    @MockBean LmsCourseClient lmsClient;
    @MockBean LmsIdentityClient identityClient;
    @MockBean ProfileEvidenceClient evidenceClient;
    @MockBean SkillCatalogClient catalogClient;

    private final List<UUID> testUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (UUID id : testUserIds) {
            jdbc.update("DELETE FROM learning.learning_path_steps WHERE path_id IN "
                    + "(SELECT id FROM learning.learning_paths WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM learning.learning_paths WHERE user_id = ?", id);
        }
    }

    @Test
    void noHistoryReturnsEmptyItems() throws Exception {
        callHistory(newUser())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void archivedPathsListedNewestFirstWithoutRadar() throws Exception {
        UUID user = newUser();
        OffsetDateTime now = OffsetDateTime.now();
        UUID older = insertArchived(user, 30, now.minusDays(10), now.minusDays(5));
        UUID newer = insertArchived(user, 50, now.minusDays(4), now.minusDays(1));
        insertStep(older, 1, "DONE");
        insertStep(newer, 1, "TODO");

        callHistory(user)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(newer.toString()))
                .andExpect(jsonPath("$.items[1].id").value(older.toString()))
                .andExpect(jsonPath("$.items[0].radar").doesNotExist())
                .andExpect(jsonPath("$.items[0].steps").doesNotExist());
    }

    @Test
    void itemHasProgressAndReadinessAtStart() throws Exception {
        UUID user = newUser();
        OffsetDateTime now = OffsetDateTime.now();
        UUID path = insertArchived(user, 40, now.minusDays(3), now.minusDays(1));
        insertStep(path, 1, "DONE");
        insertStep(path, 2, "TODO");
        insertStep(path, 3, "TODO");

        callHistory(user)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].readinessAtStart").value(40))
                .andExpect(jsonPath("$.items[0].progress.done").value(1))
                .andExpect(jsonPath("$.items[0].progress.total").value(3))
                .andExpect(jsonPath("$.items[0].progress.percent").value(33))
                .andExpect(jsonPath("$.items[0].createdAt").isNotEmpty())
                .andExpect(jsonPath("$.items[0].archivedAt").isNotEmpty());
    }

    @Test
    void positionTargetHasName() throws Exception {
        UUID user = newUser();
        OffsetDateTime now = OffsetDateTime.now();
        insertArchived(user, 40, now.minusDays(3), now.minusDays(1));

        callHistory(user)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].target.type").value("POSITION"))
                .andExpect(jsonPath("$.items[0].target.id").value(POSITION.toString()))
                .andExpect(jsonPath("$.items[0].target.name").value("Java Backend Fresher"));
    }

    @Test
    void activePathIsNotInHistory() throws Exception {
        UUID user = newUser();
        OffsetDateTime now = OffsetDateTime.now();
        jdbc.update("INSERT INTO learning.learning_paths "
                + "(id, user_id, target_type, target_id, readiness_at_start, status, created_at, archived_at, active_user_id) "
                + "VALUES (?, ?, 'POSITION', ?, 40, 'ACTIVE', ?, NULL, ?)",
                UUID.randomUUID(), user, POSITION, now, user);

        callHistory(user)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void otherCandidateHistoryIsolated() throws Exception {
        UUID owner = newUser();
        UUID other = newUser();
        OffsetDateTime now = OffsetDateTime.now();
        insertArchived(owner, 40, now.minusDays(3), now.minusDays(1));

        callHistory(owner).andExpect(jsonPath("$.items.length()").value(1));
        callHistory(other)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void hrTokenIs403() throws Exception {
        String token = jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID());

        mvc.perform(get("/me/learning-path/history").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void noTokenIs401() throws Exception {
        mvc.perform(get("/me/learning-path/history"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    // ---- Hỗ trợ ----

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        testUserIds.add(id);
        return id;
    }

    private UUID insertArchived(UUID user, int readiness, OffsetDateTime createdAt, OffsetDateTime archivedAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO learning.learning_paths "
                + "(id, user_id, target_type, target_id, readiness_at_start, status, created_at, archived_at, active_user_id) "
                + "VALUES (?, ?, 'POSITION', ?, ?, 'ARCHIVED', ?, ?, NULL)",
                id, user, POSITION, readiness, createdAt, archivedAt);
        return id;
    }

    private void insertStep(UUID pathId, int order, String stepStatus) {
        jdbc.update("INSERT INTO learning.learning_path_steps "
                + "(path_id, step_order, skill_id, lms_course_id, mandatory, status, done_at) "
                + "VALUES (?, ?, ?, ?, TRUE, ?, ?)",
                pathId, order, SKILL, "LMS-C-TEST-" + order, stepStatus,
                "DONE".equals(stepStatus) ? OffsetDateTime.now() : null);
    }

    private ResultActions callHistory(UUID userId) throws Exception {
        String token = jwt.generateJwtToken(userId, Role.CANDIDATE, null);
        return mvc.perform(get("/me/learning-path/history").header("Authorization", "Bearer " + token));
    }
}
