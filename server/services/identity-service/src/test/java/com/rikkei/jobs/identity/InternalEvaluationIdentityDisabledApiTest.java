package com.rikkei.jobs.identity;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "app.evaluation.internal-key=")
class InternalEvaluationIdentityDisabledApiTest extends InternalUserApiTest {
    @Test
    void rejectsLegacyKeyWhenEvaluationKeyIsUnset() throws Exception {
        mvc.perform(post("/internal/evaluation-identities/mentor").header("X-Internal-Key", "test-key")
                .contentType(MediaType.APPLICATION_JSON).content("{\"mentorEmail\":\"mentor@example.test\"}"))
                .andExpect(status().isUnauthorized());
    }
}
