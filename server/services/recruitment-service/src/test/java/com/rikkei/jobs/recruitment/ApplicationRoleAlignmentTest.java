package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.client.CandidateIdentity;
import com.rikkei.jobs.recruitment.client.IdentityCandidateClient;
import com.rikkei.jobs.recruitment.client.JobMatchClient;
import java.util.UUID;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.MockBean;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@org.springframework.test.context.TestPropertySource(properties = "app.recruitment.internal-service-key=rounds-test-key")
class ApplicationRoleAlignmentTest extends ApplicationIntegrationSupport {
    @MockBean IdentityCandidateClient identities;
    @MockBean JobMatchClient matches;
    @org.junit.jupiter.api.BeforeEach void mockReads() {
        when(identities.get(user)).thenReturn(new CandidateIdentity(user, "Applicant", "applicant@example.test"));
        when(identities.getBatch(anyList())).thenReturn(Map.of(user, new CandidateIdentity(user, "Applicant", "applicant@example.test")));
        when(matches.get(any(UUID.class), any(UUID.class), anyString())).thenReturn(Optional.empty());
    }
    @Test void administratorCanReadButCannotChangeApplication() throws Exception {
        UUID id = apply();
        String admin = token(UUID.randomUUID(), Role.ADMIN, null);
        mvc.perform(get("/recruitment/staff/applications").header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(get("/recruitment/applications/{id}", id).header("Authorization", admin))
            .andExpect(status().isOk());
        verifyNoInteractions(matches);
        mvc.perform(get("/recruitment/applications/{id}/cv", id).header("Authorization", admin))
            .andExpect(status().isOk());
        mvc.perform(post("/recruitment/applications/{id}/transition", id).header("Authorization", admin)
            .contentType("application/json").content("{\"toStatus\":\"SCREENING\"}"))
            .andExpect(status().isForbidden());
    }

    @Test void contactRequiresExplicitAuditedReadAfterApplicationAuthorization() throws Exception {
        UUID id = apply();
        when(contacts.phone(eq(user), anyString())).thenReturn("0912345678");
        mvc.perform(get("/recruitment/applications/{id}", id)
            .header("Authorization", token(UUID.randomUUID(), Role.HR, company)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.candidate.phone").isEmpty())
            .andExpect(jsonPath("$.candidate.email").isEmpty());
        verifyNoInteractions(contacts);
        mvc.perform(get("/candidates/{id}/contact", user)
            .header("Authorization", token(UUID.randomUUID(), Role.HR, company)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.phone").value("0912345678"));
        clearInvocations(contacts);
        mvc.perform(get("/recruitment/applications/{id}", id)
            .header("Authorization", token(UUID.randomUUID(), Role.HR, UUID.randomUUID())))
            .andExpect(status().isNotFound());
        verifyNoInteractions(contacts);
    }

    @Test void mentorCannotReadOrChangePreviouslyAssignedRound() throws Exception {
        UUID id = apply();
        String hr = token(UUID.randomUUID(), Role.HR, company);
        for (String target : new String[]{"SCREENING", "INTERVIEW"}) {
            mvc.perform(post("/recruitment/applications/{id}/transition", id).header("Authorization", hr)
                .contentType("application/json").content("{\"toStatus\":\"" + target + "\"}"))
                .andExpect(status().isOk());
        }
        UUID round = UUID.randomUUID();
        jdbc.update("""
            insert into recruitment.interview_rounds(id, application_id, round_no, name, interviewer_email, result, created_at)
            values (?, ?, 1, 'Technical', 'mentor@example.test', 'PENDING', ?)
            """, round, id, java.sql.Timestamp.from(NOW));
        confirmEndedInterview(round);
        UUID mentorId = UUID.randomUUID();
        String bearer = token(mentorId, Role.MENTOR, null);

        mvc.perform(get("/recruitment/mentor/rounds").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(put("/recruitment/mentor/rounds/{id}", round).header("Authorization", bearer)
            .contentType("application/json").content("{\"result\":\"PASS\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/internal/mentor-rounds").header("Authorization", bearer)
            .header("X-Internal-Key", "rounds-test-key")).andExpect(status().isForbidden());
        org.assertj.core.api.Assertions.assertThat(count("interview_round_revisions")).isZero();

        mvc.perform(get("/recruitment/applications/{id}", id).header("Authorization", hr))
            .andExpect(status().isOk()).andExpect(jsonPath("$.rounds[0].result").value("PENDING"));
        mvc.perform(put("/recruitment/applications/{id}/rounds/{roundId}", id, round).header("Authorization", hr)
            .contentType("application/json").content("{\"result\":\"PASS\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.result").value("PASS"));
    }
}
