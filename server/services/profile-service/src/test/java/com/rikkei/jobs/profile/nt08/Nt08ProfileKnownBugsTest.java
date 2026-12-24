package com.rikkei.jobs.profile.nt08;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * NT-08: tái hiện lỗi đã ghi trong docs/bugs.md (tag {@code nt08-bug}, không chạy trong CI).
 * Cấu hình giống {@link Nt08ProfileSecurityTest} để dùng chung Spring context.
 */
@Tag("nt08-bug")
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:nt08_profile;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=" + Nt08Security.TEST_SECRET,
    "app.sync.nightly-cron=-",
    "app.sync.on-open-enabled=false",
    "logging.level.root=WARN"
})
@AutoConfigureMockMvc
class Nt08ProfileKnownBugsTest {

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;

    /**
     * BUG-04: ô headline (và họ tên) nhận số điện thoại/email. Bản ghi đi thẳng vào nguồn ứng viên công khai mà HR tìm,
     * xem thẻ và xuất Excel, nên HR có liên hệ trước khi được mở. Mong đợi: API từ chối (400) hoặc che đi.
     */
    @Test
    void bug04ContactInFreeTextReachesHrFeed() throws Exception {
        UUID candidate = UUID.randomUUID();
        jdbc.update("insert into profile.candidate_profiles(user_id,full_name,email,phone,program,class_code,"
            + "course_name,visibility,consent_at,updated_at) values (?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
            candidate, "Ứng viên NT08", "hidden@example.test", "0911111111", "IOC", "K62", "Java", "PUBLIC");
        String update = """
            {"fullName":"Ứng viên NT08","email":"hidden@example.test",
             "headline":"Java dev, gọi 0987 654 321 hoặc mail leak@example.test"}
            """;
        int saved = mvc.perform(put("/profiles/me").header("Authorization", bearer(candidate, Role.CANDIDATE))
            .contentType(MediaType.APPLICATION_JSON).content(update)).andReturn().getResponse().getStatus();
        if (saved == 400) {
            return; // Đã chặn ở đầu vào: lỗi được sửa.
        }
        String feed = mvc.perform(get("/internal/profiles/public-candidates").param("userIds", candidate.toString())
                .header("Authorization", bearer(UUID.randomUUID(), Role.HR)).header("X-Internal-Key", "dev-internal-key"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(Nt08Security.textLeaks(feed, "public-candidates")).as("liên hệ lọt qua headline").isEmpty();
    }

    String bearer(UUID user, Role role) {
        return "Bearer " + jwt.generateJwtToken(user, role, null);
    }
}
