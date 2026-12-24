package com.rikkei.jobs.common.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/** NT-09: suy ra entity/entity_id từ route, che query nhạy cảm, lấy IP thật sau proxy. */
class AuditLogFilterTest {

    @Test
    void entityComesFromTheSegmentBeforeTheLastPathVariable() {
        assertThat(AuditLogFilter.entityOf("PATCH", "/admin/users/{id}/lock", Map.of("id", "u-1"), null))
                .containsExactly("users", "u-1");
        assertThat(AuditLogFilter.entityOf("DELETE", "/jobs/{jobId}/shortlist/{candidateId}",
                Map.of("jobId", "j-1", "candidateId", "c-9"), null))
                .containsExactly("shortlist", "c-9");
        assertThat(AuditLogFilter.entityOf("PUT", "/jobs/{jobId}", Map.of("jobId", "j-1"), null))
                .containsExactly("jobs", "j-1");
    }

    @Test
    void createUsesTheCollectionAndTheNewId() {
        assertThat(AuditLogFilter.entityOf("POST", "/jobs", Map.of(), "new-1")).containsExactly("jobs", "new-1");
        assertThat(AuditLogFilter.entityOf("POST", "/jobs/{jobId}/rounds", Map.of("jobId", "j-1"), "r-7"))
                .containsExactly("rounds", "r-7");
        // Không có id trong response: quay về biến đường dẫn.
        assertThat(AuditLogFilter.entityOf("POST", "/jobs/{jobId}/rounds", Map.of("jobId", "j-1"), null))
                .containsExactly("jobs", "j-1");
    }

    @Test
    void routesWithoutVariablesUseTheLastStaticSegmentExceptMe() {
        assertThat(AuditLogFilter.entityOf("POST", "/auth/login", Map.of(), null)).containsExactly("login", null);
        assertThat(AuditLogFilter.entityOf("PUT", "/profiles/me", Map.of(), null)).containsExactly("profiles", null);
        assertThat(AuditLogFilter.entityOf("POST", "/", Map.of(), null)).containsExactly(null, null);
    }

    @Test
    void secretsInQueryAreMasked() {
        assertThat(AuditLogFilter.maskQuery("token=abc&page=2&newPassword=x1&apiKey=k&ticket=t"))
                .isEqualTo("token=***&page=2&newPassword=***&apiKey=***&ticket=***");
        assertThat(AuditLogFilter.maskQuery(null)).isNull();
    }

    @Test
    void clientIpPrefersFirstForwardedAddress() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.18.0.5");
        assertThat(AuditLogFilter.clientIp(request)).isEqualTo("172.18.0.5");
        request.addHeader("X-Real-IP", "10.0.0.2");
        assertThat(AuditLogFilter.clientIp(request)).isEqualTo("10.0.0.2");
        request.addHeader("X-Forwarded-For", "203.0.113.7, 172.18.0.9");
        assertThat(AuditLogFilter.clientIp(request)).isEqualTo("203.0.113.7");
    }
}
