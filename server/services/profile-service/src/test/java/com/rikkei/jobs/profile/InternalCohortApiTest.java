package com.rikkei.jobs.profile;

import com.rikkei.jobs.profile.controller.InternalCohortController;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử endpoint nội bộ trả cohort (tên, lớp, khoá) của ứng viên cho learning-service (DT-04).
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dt04_cohort_api;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.profile.internal-service-key=cohort-test",
    "logging.level.root=WARN", "debug=false"
})
@AutoConfigureMockMvc
class InternalCohortApiTest {
    private static final String KEY = "cohort-test";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    private UUID seedProfile() {
        UUID user = UUID.randomUUID();
        jdbc.update("insert into profile.candidate_profiles(user_id,full_name,email,phone,program,class_code,"
                + "course_name,visibility,updated_at) values (?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP)",
            user, "Nguyễn Văn An", user + "@example.test", "0912345678", "Kỹ sư phần mềm",
            "KS25-CNTT1", "K25", "PRIVATE");
        return user;
    }

    @Test
    void returnsCohortWithValidKey() throws Exception {
        UUID user = seedProfile();
        mvc.perform(get("/internal/profiles/{id}/cohort", user).header("X-Internal-Key", KEY))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.fullName").value("Nguyễn Văn An"))
            .andExpect(jsonPath("$.classCode").value("KS25-CNTT1"))
            .andExpect(jsonPath("$.courseName").value("K25"));
    }

    @Test
    void rejectsMissingKey() throws Exception {
        UUID user = seedProfile();
        mvc.perform(get("/internal/profiles/{id}/cohort", user))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsWrongKey() throws Exception {
        UUID user = seedProfile();
        mvc.perform(get("/internal/profiles/{id}/cohort", user).header("X-Internal-Key", "sai-khoa"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsAllWhenConfiguredKeyIsBlank() {
        UUID user = seedProfile();
        InternalCohortController unconfigured = new InternalCohortController(jdbc, "");
        for (String header : new String[]{"", "any-key", KEY, null}) {
            assertThatThrownBy(() -> unconfigured.cohort(user, header))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                    ex -> assertThat(ex.getStatusCode().value()).isEqualTo(401));
        }
    }

    @Test
    void returns404WhenProfileMissing() throws Exception {
        mvc.perform(get("/internal/profiles/{id}/cohort", UUID.randomUUID()).header("X-Internal-Key", KEY))
            .andExpect(status().isNotFound());
    }

    @Test
    void doesNotRequireJwt() throws Exception {
        UUID user = seedProfile();
        // Không gửi Authorization nhưng có khoá nội bộ vẫn phải qua được lớp bảo mật.
        mvc.perform(get("/internal/profiles/{id}/cohort", user).header("X-Internal-Key", KEY))
            .andExpect(status().isOk());
    }
}
