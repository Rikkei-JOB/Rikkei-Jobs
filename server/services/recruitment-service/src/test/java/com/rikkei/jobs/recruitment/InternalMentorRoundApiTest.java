package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "app.recruitment.internal-service-key=rounds-test")
class InternalMentorRoundApiTest extends ApplicationIntegrationSupport {
    @Test void mentorGetsOnlyOwnRoundsWithCandidate() throws Exception {
        UUID application = apply();
        UUID own = round(application, 1, "Mentor@Example.Test");
        round(application, 2, "other@example.test");
        UUID mentor = UUID.randomUUID();
        when(mentors.email(mentor)).thenReturn("mentor@example.test");
        mvc.perform(get("/internal/mentor-rounds").header("X-Internal-Key", "rounds-test")
                .header("Authorization", token(mentor, Role.MENTOR, null)))
            .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].roundId").value(own.toString()))
            .andExpect(jsonPath("$[0].userId").value(user.toString()));
    }

    @Test void requiresKeyAndMentorRole() throws Exception {
        mvc.perform(get("/internal/mentor-rounds").header("X-Internal-Key", "wrong")
            .header("Authorization", token(UUID.randomUUID(), Role.MENTOR, null))).andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/mentor-rounds").header("X-Internal-Key", "rounds-test")
            .header("Authorization", token(UUID.randomUUID(), Role.HR, company))).andExpect(status().isForbidden());
    }

    private UUID round(UUID application, int no, String email) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into recruitment.interview_rounds(id,application_id,round_no,name,interviewer_email,result,created_at)"
            + " values(?,?,?,?,?,'PENDING',current_timestamp)", id, application, no, "Vòng " + no, email);
        return id;
    }
}
