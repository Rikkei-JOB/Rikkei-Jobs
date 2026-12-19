package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class HrInterviewerSelectionApiTest extends ApplicationIntegrationSupport {
    @Test void createsRoundUsingVerifiedInterviewerEmail() throws Exception {
        String hr = token(UUID.randomUUID(), Role.HR, company);
        UUID id = interviewApplication(hr);
        mvc.perform(post("/recruitment/applications/{id}/rounds", id)
                .header("Authorization", hr).contentType("application/json")
                .content("{\"name\":\"Kỹ thuật\",\"interviewerId\":\"" + interviewerId("hr@example.test") + "\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.interviewerEmail").value("hr@example.test"));
    }

    @Test void rejectsEmailOnlyRequest() throws Exception {
        String hr = token(UUID.randomUUID(), Role.HR, company);
        UUID id = interviewApplication(hr);
        mvc.perform(post("/recruitment/applications/{id}/rounds", id)
                .header("Authorization", hr).contentType("application/json")
                .content("{\"name\":\"Kỹ thuật\",\"interviewerEmail\":\"hr@example.test\"}"))
            .andExpect(status().isBadRequest());
        assertThat(count("interview_rounds")).isZero();
    }

    @Test void rejectsStaleOrForeignInterviewer() throws Exception {
        String hr = token(UUID.randomUUID(), Role.HR, company);
        UUID id = interviewApplication(hr);
        UUID unavailable = UUID.randomUUID();
        when(interviewers.resolve(company, unavailable)).thenThrow(new ConflictException("HR không khả dụng."));
        mvc.perform(post("/recruitment/applications/{id}/rounds", id)
                .header("Authorization", hr).contentType("application/json")
                .content("{\"name\":\"Kỹ thuật\",\"interviewerId\":\"" + unavailable + "\"}"))
            .andExpect(status().isConflict());
        assertThat(count("interview_rounds")).isZero();
    }

    @Test void dependencyFailureDoesNotCreateRound() throws Exception {
        String hr = token(UUID.randomUUID(), Role.HR, company);
        UUID id = interviewApplication(hr);
        UUID interviewer = interviewerId("hr@example.test");
        when(interviewers.resolve(company, interviewer))
            .thenThrow(new RecruitmentDependencyException(503, "DEPENDENCY_UNAVAILABLE", "Thử lại."));
        mvc.perform(post("/recruitment/applications/{id}/rounds", id)
                .header("Authorization", hr).contentType("application/json")
                .content("{\"name\":\"Kỹ thuật\",\"interviewerId\":\"" + interviewer + "\"}"))
            .andExpect(status().isServiceUnavailable());
        assertThat(count("interview_rounds")).isZero();
    }

    @Test void replaysRoundCreationWithoutWritingAnotherRound() throws Exception {
        String hr = token(UUID.randomUUID(), Role.HR, company);
        UUID applicationId = interviewApplication(hr);
        UUID roundId = UUID.randomUUID();
        String payload = "{\"name\":\"Kỹ thuật\",\"interviewerId\":\"" + interviewerId("hr@example.test")
            + "\",\"roundId\":\"" + roundId + "\"}";
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/recruitment/applications/{id}/rounds", applicationId)
                    .header("Authorization", hr).contentType("application/json").content(payload))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(roundId.toString()));
        }
        user = UUID.randomUUID();
        UUID anotherApplication = interviewApplication(hr);
        mvc.perform(post("/recruitment/applications/{id}/rounds", anotherApplication)
                .header("Authorization", hr).contentType("application/json").content(payload))
            .andExpect(status().isConflict());
        assertThat(count("interview_rounds")).isEqualTo(1);
    }

    private UUID interviewApplication(String hr) throws Exception {
        UUID id = apply();
        for (String target : new String[]{"SCREENING", "INTERVIEW"}) {
            mvc.perform(post("/recruitment/applications/{id}/transition", id)
                    .header("Authorization", hr).contentType("application/json")
                    .content("{\"toStatus\":\"" + target + "\"}"))
                .andExpect(status().isOk());
        }
        return id;
    }
}
