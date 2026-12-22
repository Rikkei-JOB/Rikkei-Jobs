package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.CohortInfo;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsEnrollment;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.client.ProfileCohortClient;
import com.rikkei.jobs.learning.client.ProfileEvidenceClient;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.service.CohortSyncService;
import com.rikkei.jobs.learning.service.EnrollmentRefreshJob;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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
 * Kiểm thử tích hợp luồng đồng bộ cohort của M1 trên H2: ghi danh, profile lỗi, job bù, ghi danh lần hai.
 * Bật {@code refresh-enabled} để có bean {@link EnrollmentRefreshJob} (profile h2 mặc định tắt).
 */
@SpringBootTest(properties = {
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.learning.refresh-enabled=true"
})
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class CohortSyncIntegrationTest {

    private static final UUID REST_API = UUID.fromString("00000000-0000-0000-0001-000000000005");
    private static final String SPRING = "LMS-C-SPRING-01";
    private static final String LMS_USER = "lms-sv-001";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired EnrollmentRepository enrollmentRepository;
    @Autowired CohortSyncService cohortSyncService;
    @Autowired EnrollmentRefreshJob refreshJob;

    @MockBean ProfileCohortClient profileCohortClient;
    @MockBean LmsCourseClient lmsCourseClient;
    @MockBean LmsIdentityClient lmsIdentityClient;
    @MockBean ProfileEvidenceClient profileEvidenceClient;

    private final List<UUID> testUserIds = new ArrayList<>();

    @BeforeEach
    void stubClients() {
        when(lmsIdentityClient.lmsUserId(any())).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, SPRING))
                .thenReturn(new LmsEnrollment(LMS_USER, SPRING, 0, null, "ENROLLED", Instant.now()));
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : testUserIds) {
            enrollmentRepository.deleteAll(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(id));
            jdbc.update("delete from learning.candidate_cohorts where user_id = ?", id);
        }
    }

    @Test
    void enrollCreatesCohortRow() throws Exception {
        UUID userId = newUserId();
        stubCohort(userId, "Nguyễn Văn A", "JAVA-01", "Java Backend");

        doEnroll(userId).andExpect(status().isCreated());

        Map<String, Object> row = singleRow(userId);
        assertThat(row.get("full_name")).isEqualTo("Nguyễn Văn A");
        assertThat(row.get("class_code")).isEqualTo("JAVA-01");
        assertThat(row.get("course_name")).isEqualTo("Java Backend");
    }

    @Test
    void enrollSucceedsWhenProfileDown() throws Exception {
        UUID userId = newUserId();
        when(profileCohortClient.find(userId))
                .thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        doEnroll(userId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ENROLLED"))
                .andExpect(jsonPath("$.lmsCourseId").value(SPRING))
                .andExpect(jsonPath("$.evidenceSynced").value(false));

        assertThat(countRows(userId)).isZero();
    }

    @Test
    void jobBackfillsCompletedUserAfterProfileRecovers() {
        UUID userId = newUserId();
        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setLmsCourseId(SPRING);
        e.setSkillId(REST_API);
        e.setStatus(EnrollmentStatus.COMPLETED);
        e.setProgress(100);
        e.setEnrolledAt(Instant.now());
        e.setEvidenceSyncedAt(Instant.now());
        enrollmentRepository.save(e);
        assertThat(countRows(userId)).isZero();
        stubCohort(userId, "Trần Thị B", "JAVA-02", "Java Backend");

        refreshJob.runOnce();

        assertThat(singleRow(userId).get("class_code")).isEqualTo("JAVA-02");
    }

    @Test
    void secondEnrollUpdatesNotDuplicates() throws Exception {
        UUID userId = newUserId();
        stubCohort(userId, "Lê Văn C", "JAVA-03", "Java Backend");
        doEnroll(userId).andExpect(status().isCreated());

        stubCohort(userId, "Lê Văn C", "JAVA-04", "Java Nâng cao");
        cohortSyncService.sync(userId);

        assertThat(countRows(userId)).isEqualTo(1);
        Map<String, Object> row = singleRow(userId);
        assertThat(row.get("class_code")).isEqualTo("JAVA-04");
        assertThat(row.get("course_name")).isEqualTo("Java Nâng cao");
    }

    // ---- Hỗ trợ ----

    private void stubCohort(UUID userId, String name, String classCode, String course) {
        when(profileCohortClient.find(userId)).thenReturn(Optional.of(new CohortInfo(name, classCode, course)));
    }

    private UUID newUserId() {
        UUID id = UUID.randomUUID();
        testUserIds.add(id);
        return id;
    }

    private int countRows(UUID userId) {
        Integer n = jdbc.queryForObject(
                "select count(*) from learning.candidate_cohorts where user_id = ?", Integer.class, userId);
        return n == null ? 0 : n;
    }

    private Map<String, Object> singleRow(UUID userId) {
        assertThat(countRows(userId)).isEqualTo(1);
        return jdbc.queryForMap("select * from learning.candidate_cohorts where user_id = ?", userId);
    }

    private ResultActions doEnroll(UUID userId) throws Exception {
        String token = jwt.generateJwtToken(userId, Role.CANDIDATE, null);
        return mvc.perform(post("/me/enrollments")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmsCourseId\":\"" + SPRING + "\",\"skillId\":\"" + REST_API + "\"}"));
    }
}
