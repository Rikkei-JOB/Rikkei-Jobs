package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.assessment.client.ProfileSkillClient;
import com.rikkei.jobs.assessment.client.ProfileSkillClient.OwnSkill;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

/** Kiểm thử phân quyền, cách ly chủ sở hữu JWT và xử lý lỗi cho {@code GET /me/skill-comparison}. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg02_m4_security;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureMockMvc
class SkillComparisonSecurityApiTest {

    private static final String URL = "/me/skill-comparison";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @MockBean ProfileSkillClient profileSkillClient;

    private String bearer(UUID userId, Role role) {
        return "Bearer " + jwt.generateJwtToken(userId, role, null);
    }

    private static UUID skillId(String code) {
        return UUID.nameUUIDFromBytes(("skill:" + code).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get(URL))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(profileSkillClient);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"HR", "MENTOR", "STAFF", "ADMIN"})
    void nonCandidateRolesAre403(Role role) throws Exception {
        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), role)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(profileSkillClient);
    }

    @Test
    void queryUserIdIsIgnored() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        String authOfA = bearer(userA, Role.CANDIDATE);
        UUID javaId = skillId("JAVA");

        when(profileSkillClient.readOwnSkills(anyString())).thenReturn(List.of(
                new OwnSkill(javaId, "JAVA", "Tên JAVA", BigDecimal.valueOf(60), BigDecimal.valueOf(80))));

        mvc.perform(get(URL)
                        .param("userId", otherUserId.toString())
                        .header(HttpHeaders.AUTHORIZATION, authOfA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].skill.id").value(javaId.toString()))
                .andExpect(jsonPath("$[0].skill.code").value("JAVA"))
                .andExpect(jsonPath("$[0].measured").value(60))
                .andExpect(jsonPath("$[0].self").value(80))
                .andExpect(jsonPath("$[0].gap").value(20))
                .andExpect(jsonPath("$[0].flag").value("OVER"));

        ArgumentCaptor<String> headerCaptor = ArgumentCaptor.forClass(String.class);
        verify(profileSkillClient, times(1)).readOwnSkills(headerCaptor.capture());
        verifyNoMoreInteractions(profileSkillClient);

        // Chỉ chuyển tiếp đúng header Authorization của ứng viên A, không dùng userId từ query string
        assertThat(headerCaptor.getValue()).isEqualTo(authOfA);
        assertThat(headerCaptor.getValue()).doesNotContain(otherUserId.toString());
    }

    @Test
    void profileUnavailableIs503() throws Exception {
        when(profileSkillClient.readOwnSkills(anyString()))
                .thenThrow(new ExternalUnavailableException("profile-service không phản hồi"));

        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), Role.CANDIDATE)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
    }

    @Test
    void unexpectedErrorIs500NotLeaked() throws Exception {
        when(profileSkillClient.readOwnSkills(anyString()))
                .thenThrow(new RuntimeException("chi tiết nội bộ"));

        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), Role.CANDIDATE)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("chi tiết nội bộ"))));
    }
}
