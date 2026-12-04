package com.rikkei.jobs.identity.nt08;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import com.rikkei.jobs.identity.client.LmsClient;
import com.rikkei.jobs.identity.entity.User;
import com.rikkei.jobs.identity.repository.PasswordResetTokenRepository;
import com.rikkei.jobs.identity.repository.UserRepository;
import com.rikkei.jobs.identity.service.MailService;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * NT-08 · identity-service (đăng nhập, tài khoản, quản trị người dùng, API nội bộ).
 * Kiểm quyền 403, API nội bộ cần khoá dịch vụ, token xấu 401, SQL injection ở ô tìm và ô đăng nhập, ràng buộc DB.
 */
@Tag(Nt08Security.TAG)
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:nt08_identity;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=" + Nt08Security.TEST_SECRET,
    "app.dev-data.enabled=false",
    "app.lms.base-url=http://localhost:0",
    "app.mail.enabled=false"
})
@AutoConfigureMockMvc
class Nt08IdentitySecurityTest {

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired UserRepository users;
    @Autowired PasswordResetTokenRepository resetTokens;
    @Autowired JdbcTemplate jdbc;
    @MockBean LmsClient lms;
    @MockBean MailService mail;

    User admin;
    User candidate;

    @BeforeEach
    void seed() {
        resetTokens.deleteAll();
        users.deleteAll();
        admin = user("admin@nt08.test", Role.ADMIN, "lms-nt08-ad");
        candidate = user("candidate@nt08.test", Role.CANDIDATE, "lms-nt08-sv");
    }

    private User user(String email, Role role, String lms) {
        User u = new User();
        u.setEmail(email);
        u.setFullName("Người dùng NT08");
        u.setRole(role);
        u.setLmsUserId(lms);
        return users.save(u);
    }

    private String bearer(UUID id, Role role) {
        return "Bearer " + jwt.generateJwtToken(id, role, null);
    }

    /** identity kiểm tài khoản còn tồn tại và đang hoạt động ở mỗi request, nên token phải thuộc người có thật. */
    private String bearerOf(Role role) {
        User u = user(role.name().toLowerCase() + "-" + UUID.randomUUID() + "@nt08.test", role, null);
        return bearer(u.getId(), role);
    }

    // ---------- Sai vai trò → 403 ----------

    static Stream<Arguments> wrongRole() {
        return Stream.of(
            Arguments.of(Role.CANDIDATE, "/admin/users"),
            Arguments.of(Role.HR, "/admin/users/summary"),
            Arguments.of(Role.STAFF, "/admin/users"),
            Arguments.of(Role.MENTOR, "/admin/users/summary"));
    }

    @ParameterizedTest(name = "{0} GET {1} → 403")
    @MethodSource("wrongRole")
    void wrongRoleIsForbidden(Role role, String url) throws Exception {
        mvc.perform(get(url).header("Authorization", bearerOf(role)))
            .andExpect(status().isForbidden());
    }

    @Test
    void staffCannotLockAccounts() throws Exception {
        mvc.perform(patch("/admin/users/" + candidate.getId() + "/lock")
                .header("Authorization", bearerOf(Role.STAFF))
                .contentType("application/json").content("{\"reason\":\"Thử khoá trái phép\"}"))
            .andExpect(status().isForbidden());
        assertThat(users.findById(candidate.getId()).orElseThrow().getStatus().toString()).isEqualTo("ACTIVE");
    }

    // ---------- API nội bộ: JWT hợp lệ cũng không đủ, phải có khoá dịch vụ ----------

    @Test
    void internalApiRequiresServiceKey() throws Exception {
        String url = "/internal/users/" + candidate.getId();
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("Authorization", bearer(admin.getId(), Role.ADMIN)))
            .andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("X-Internal-Key", "sai-khoa")).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("X-Internal-Key", "dev-internal-key")).andExpect(status().isOk());
    }

    // ---------- Token xấu → 401 ----------

    static Stream<Arguments> badTokens() {
        return Nt08Security.badTokens(Nt08Security.TEST_SECRET, UUID.randomUUID(), Role.ADMIN, null)
            .entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "token {0} → 401")
    @MethodSource("badTokens")
    void badTokenIsUnauthorized(String kind, String token) throws Exception {
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/admin/users").header("Authorization", "Bearer " + token))
            .andExpect(status().isUnauthorized());
    }

    // ---------- SQL injection: ô tìm người dùng, ô đăng nhập ----------

    @Test
    void sqlInjectionInUserSearchIsHarmless() throws Exception {
        for (String payload : Nt08Security.SQL_INJECTION) {
            mvc.perform(get("/admin/users").param("q", payload).header("Authorization", bearer(admin.getId(), Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        }
        assertThat(users.count()).isEqualTo(2);
    }

    @Test
    void sqlInjectionInLoginNeverAuthenticates() throws Exception {
        for (String email : new String[] {"' OR '1'='1", "admin@nt08.test' --", "admin@nt08.test' OR '1'='1"}) {
            mvc.perform(post("/auth/login").contentType("application/json")
                    .content("{\"email\":\"" + email + "\",\"password\":\"' OR '1'='1\"}"))
                .andExpect(status().is4xxClientError())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
        }
    }

    // ---------- Ràng buộc DB ----------

    @Test
    void databaseRejectsInvalidRows() {
        String insert = "insert into users(id, email, full_name, role) values (?, ?, ?, ?)";
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "admin@nt08.test", "Trùng", "ADMIN"))
            .as("unique email").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "x@nt08.test", "Sai vai trò", "ROOT"))
            .as("check role").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "Hoa@NT08.test", "Chữ hoa", "HR"))
            .as("check email chữ thường").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), null, "Thiếu email", "HR"))
            .as("not null email").isInstanceOf(DataIntegrityViolationException.class);
    }
}
