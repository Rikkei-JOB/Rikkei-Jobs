package com.rikkei.jobs.profile;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.profile.repository.SkillEvidenceRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Ghi đè khoá về rỗng (vượt mặc định trong application.yml) để bảo đảm cấu hình thiếu khoá từ chối mọi lời gọi.
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg02_self_blank;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.profile.internal-service-key=",
    "logging.level.root=WARN", "debug=false"
})
@AutoConfigureMockMvc
class InternalSelfScoresBlankKeyApiTest {
    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired SkillEvidenceRepository evidences;
    UUID java;

    @BeforeEach void setup() {
        java = jdbc.queryForObject("select id from profile.skills where code='JAVA'", UUID.class);
    }

    @Test void blankConfiguredKeyRejectsEveryCallWith401() throws Exception {
        UUID user = UUID.randomUUID();
        String bearer = "Bearer " + jwt.generateJwtToken(user, Role.CANDIDATE, null);
        String path = "/internal/profiles/" + user + "/self-scores";
        String body = "[{\"skillId\":\"" + java + "\",\"score\":70}]";

        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", bearer))
            .andExpect(status().isUnauthorized());
        for (String header : new String[]{"", "   ", "any-key", "dev-internal-key"}) {
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("Authorization", bearer).header("X-Internal-Key", header))
                .andExpect(status().isUnauthorized());
        }
        assertThat(evidences.findAllByUserId(user)).isEmpty();
    }
}
