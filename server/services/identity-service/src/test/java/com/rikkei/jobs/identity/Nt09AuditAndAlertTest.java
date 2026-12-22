package com.rikkei.jobs.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.audit.AuditLogWriter;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.identity.client.LmsClient;
import com.rikkei.jobs.identity.entity.User;
import com.rikkei.jobs.identity.repository.PasswordResetTokenRepository;
import com.rikkei.jobs.identity.repository.UserRepository;
import com.rikkei.jobs.identity.service.MailService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * NT-09: thao tác ghi xuất hiện trong audit_logs (đúng người, hành động, đối tượng, IP), thao tác đọc thì không;
 * ADMIN xem được nhật ký; lỗi 500 gửi cảnh báo kèm đường dẫn và thời điểm.
 */
@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:identity-nt09;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
            "spring.datasource.driver-class-name=org.h2.Driver",
            "spring.datasource.username=sa",
            "spring.datasource.password=",
            "app.dev-data.enabled=false",
            "app.lms.base-url=http://localhost:0",
            "app.mail.enabled=false",
            "alert.environment=test"
        })
@AutoConfigureMockMvc
class Nt09AuditAndAlertTest {

    static final HttpServer HOOK;
    static final List<String> ALERTS = new CopyOnWriteArrayList<>();

    static {
        try {
            HOOK = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        HOOK.createContext("/discord", exchange -> {
            ALERTS.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        HOOK.start();
    }

    @DynamicPropertySource
    static void alertHook(DynamicPropertyRegistry registry) {
        registry.add("alert.discord-webhook-url", () -> "http://127.0.0.1:" + HOOK.getAddress().getPort() + "/discord");
    }

    @AfterAll
    static void stopHook() {
        HOOK.stop(0);
    }

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired UserRepository users;
    @Autowired PasswordResetTokenRepository resetTokens;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuditLogWriter writer;
    @MockBean LmsClient lms;
    @MockBean MailService mail;

    User admin;
    User mentor;

    @BeforeEach
    void seed() throws InterruptedException {
        writer.awaitIdle(Duration.ofSeconds(5));
        jdbc.update("DELETE FROM " + AuditLogWriter.TABLE);
        resetTokens.deleteAll();
        users.deleteAll();
        admin = user("admin@test", "Quản Trị", Role.ADMIN, "lms-ad-1");
        mentor = user("mentor@test", "Phạm Mentor", Role.MENTOR, "lms-mt-1");
        ALERTS.clear();
    }

    private User user(String email, String name, Role role, String lms) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(name);
        u.setRole(role);
        u.setLmsUserId(lms);
        return users.save(u);
    }

    private String bearer(User u) {
        return "Bearer " + jwt.generateJwtToken(u.getId(), u.getRole(), u.getCompanyId(),
                Boolean.TRUE.equals(u.getMustChangePassword()), u.getSessionVersion());
    }

    private List<Map<String, Object>> auditRows() throws InterruptedException {
        assertThat(writer.awaitIdle(Duration.ofSeconds(5))).isTrue();
        return jdbc.queryForList("SELECT user_id, action, entity, entity_id, data, ip FROM " + AuditLogWriter.TABLE + " ORDER BY id");
    }

    @Test
    void writeIsAuditedWithActorEntityAndRealIpButReadIsNot() throws Exception {
        mvc.perform(get("/admin/users").header("Authorization", bearer(admin))).andExpect(status().isOk());
        mvc.perform(patch("/admin/users/" + mentor.getId() + "/lock")
                        .header("Authorization", bearer(admin))
                        .header("X-Forwarded-For", "203.0.113.7, 172.18.0.9")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Vi phạm quy định\"}"))
                .andExpect(status().isOk());

        List<Map<String, Object>> rows = auditRows();
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row.get("USER_ID").toString()).isEqualTo(admin.getId().toString());
        assertThat(row.get("ACTION")).isEqualTo("PATCH /admin/users/{id}/lock");
        assertThat(row.get("ENTITY")).isEqualTo("users");
        assertThat(row.get("ENTITY_ID")).isEqualTo(mentor.getId().toString());
        assertThat(row.get("IP")).isEqualTo("203.0.113.7");
        assertThat(String.valueOf(row.get("DATA")))
                .contains("\"service\":\"identity-service\"")
                .contains("\"status\":200")
                .contains("\"role\":\"ADMIN\"")
                // Không lưu body: lý do khoá không nằm trong nhật ký.
                .doesNotContain("Vi phạm quy định");
    }

    @Test
    void failedAndAnonymousWritesAreAuditedWithoutSecrets() throws Exception {
        mvc.perform(patch("/admin/users/" + admin.getId() + "/lock")
                        .header("Authorization", bearer(mentor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"thử\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@test\",\"password\":\"Sai@12345\"}"));

        List<Map<String, Object>> rows = auditRows();
        assertThat(rows).extracting(r -> r.get("ACTION"))
                .containsExactly("PATCH /admin/users/{id}/lock", "POST /auth/login");
        assertThat(String.valueOf(rows.get(0).get("DATA"))).contains("\"status\":403").contains("\"role\":\"MENTOR\"");
        assertThat(rows.get(1).get("USER_ID")).isNull();
        assertThat(String.valueOf(rows.get(1).get("DATA"))).doesNotContain("Sai@12345");
    }

    @Test
    void adminReadsAuditLogsWithFiltersOthersCannot() throws Exception {
        String beforeLock = bearer(mentor);
        mvc.perform(patch("/admin/users/" + mentor.getId() + "/lock").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Khoá\"}")).andExpect(status().isOk());
        mvc.perform(patch("/admin/users/" + mentor.getId() + "/unlock").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        auditRows();

        mvc.perform(get("/admin/audit-logs").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                // Mới nhất trước, kèm email người thao tác và data dạng JSON.
                .andExpect(jsonPath("$.items[0].action").value("PATCH /admin/users/{id}/unlock"))
                .andExpect(jsonPath("$.items[0].userEmail").value("admin@test"))
                .andExpect(jsonPath("$.items[0].data.service").value("identity-service"));
        mvc.perform(get("/admin/audit-logs").param("method", "patch").param("entity", "users")
                        .param("entityId", mentor.getId().toString()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/admin/audit-logs").param("method", "GET").header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin/audit-logs").param("size", "101").header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());
        // Mở khóa không khôi phục phiên cũ. Phiên mới hợp lệ vẫn thiếu quyền Admin.
        mvc.perform(get("/admin/audit-logs").header("Authorization", beforeLock))
                .andExpect(status().isUnauthorized());
        User unlockedMentor = users.findById(mentor.getId()).orElseThrow();
        mvc.perform(get("/admin/audit-logs").header("Authorization", bearer(unlockedMentor)))
                .andExpect(status().isForbidden());
    }

    @Test
    void serverErrorSendsAlertWithPathAndTime() throws Exception {
        mvc.perform(post("/admin/ops/alert-test").header("Authorization", bearer(admin)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (ALERTS.isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertThat(ALERTS).hasSize(1);
        assertThat(ALERTS.get(0))
                .contains("Lỗi 500 ở identity-service (test)")
                .contains("POST /admin/ops/alert-test")
                .contains("Thời điểm: ")
                .contains("IllegalStateException: Lỗi thử để kiểm tra cảnh báo 5xx");
        // Người không phải ADMIN không gây được lỗi thử.
        mvc.perform(post("/admin/ops/alert-test").header("Authorization", bearer(mentor)))
                .andExpect(status().isForbidden());
    }
}
