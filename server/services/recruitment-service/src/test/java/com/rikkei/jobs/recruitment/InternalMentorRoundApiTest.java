package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "app.recruitment.internal-service-key=rounds-test")
class InternalMentorRoundApiTest extends ApplicationIntegrationSupport {
    @Test void validKeyDoesNotGrantMentorInterviewAccess() throws Exception {
        mvc.perform(get("/internal/mentor-rounds").header("X-Internal-Key", "rounds-test")
                .header("Authorization", token(UUID.randomUUID(), Role.MENTOR, null)))
            .andExpect(status().isForbidden());
    }

    @Test void requiresKeyAndMentorRole() throws Exception {
        mvc.perform(get("/internal/mentor-rounds").header("X-Internal-Key", "wrong")
            .header("Authorization", token(UUID.randomUUID(), Role.MENTOR, null))).andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/mentor-rounds").header("X-Internal-Key", "rounds-test")
            .header("Authorization", token(UUID.randomUUID(), Role.HR, company))).andExpect(status().isForbidden());
    }
}
