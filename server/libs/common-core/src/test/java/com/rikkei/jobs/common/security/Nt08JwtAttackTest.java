package com.rikkei.jobs.common.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * NT-08: bộ lọc JWT dùng chung của mọi service. Token xấu (hết hạn, ký giả, alg none, sửa vai trò, sai định dạng)
 * luôn bị từ chối 401 với định dạng lỗi {code, message}, không bao giờ lọt vào API.
 */
@Tag(Nt08Security.TAG)
@SpringBootTest(classes = RoleGuardTest.TestApp.class, properties = "app.jwt.secret=" + Nt08Security.TEST_SECRET)
@AutoConfigureMockMvc
class Nt08JwtAttackTest {

    static final UUID USER = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;

    static Stream<Arguments> badTokens() {
        return Nt08Security.badTokens(Nt08Security.TEST_SECRET, USER, Role.STAFF, null).entrySet().stream()
            .map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "token {0} → 401")
    @MethodSource("badTokens")
    void badTokenIsRejected(String kind, String token) throws Exception {
        mvc.perform(get("/demo/staff").header("Authorization", "Bearer " + token))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void expiredTokenSaysExpired() throws Exception {
        String token = Nt08Security.expiredToken(Nt08Security.TEST_SECRET, USER, Role.STAFF, null);
        mvc.perform(get("/demo/staff").header("Authorization", "Bearer " + token))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Token đã hết hạn"));
    }

    @Test
    void tamperedRoleCannotEscalateToAdmin() throws Exception {
        String staff = jwt.generateJwtToken(USER, Role.STAFF, null);
        mvc.perform(get("/demo/admin").header("Authorization", "Bearer " + staff)).andExpect(status().isForbidden());
        String admin = Nt08Security.tamperedRoleToken(staff, Role.ADMIN);
        mvc.perform(get("/demo/admin").header("Authorization", "Bearer " + admin)).andExpect(status().isUnauthorized());
    }

    @Test
    void missingOrMalformedHeaderIs401() throws Exception {
        for (Map.Entry<String, String> header : Map.of(
            "không có Bearer", jwt.generateJwtToken(USER, Role.STAFF, null),
            "Bearer rỗng", "Bearer ",
            "Basic", "Basic YWRtaW46YWRtaW4=").entrySet()) {
            mvc.perform(get("/demo/staff").header("Authorization", header.getValue()))
                .andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/demo/staff")).andExpect(status().isUnauthorized());
    }

    @Test
    void mustChangePasswordTokenIsBlocked() throws Exception {
        String token = jwt.generateJwtToken(USER, Role.STAFF, null, true);
        mvc.perform(get("/demo/staff").header("Authorization", "Bearer " + token))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("MUST_CHANGE_PASSWORD"));
    }

    @Test
    void validTokenStillWorks() throws Exception {
        mvc.perform(get("/demo/staff").header("Authorization", "Bearer " + jwt.generateJwtToken(USER, Role.STAFF, null)))
            .andExpect(status().isOk());
    }
}
