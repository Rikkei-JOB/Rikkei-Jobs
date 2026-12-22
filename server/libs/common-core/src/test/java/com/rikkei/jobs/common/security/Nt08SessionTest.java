package com.rikkei.jobs.common.security;

import com.rikkei.jobs.common.config.security.jwt.*;
import com.rikkei.jobs.common.config.security.principle.Role;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("nt08")
class Nt08SessionTest {
    @Test
    void downstreamRejectsRevocationOrUnavailableIdentityOnNextRequest() throws Exception {
        var props = new JwtProperties();
        props.setSecret("test_secret_test_secret_test_secret_test_secret");
        var status = new AtomicInteger();
        var jwt = new JwtUtils(props, token -> status.get());
        var filter = new JwtAuthenticationFilter(jwt);
        var token = jwt.generateJwtToken(UUID.randomUUID(), Role.CANDIDATE, null);
        for (int next : new int[]{204, 401, 503}) {
            status.set(next);
            var request = new MockHttpServletRequest();
            request.addHeader("Authorization", "Bearer " + token);
            var response = new MockHttpServletResponse();
            var chain = new MockFilterChain();
            try {
                filter.doFilter(request, response, chain);
                assertThat(chain.getRequest() != null).isEqualTo(next == 204);
                assertThat(response.getStatus()).isEqualTo(next == 204 ? 200 : next);
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
    }
}
