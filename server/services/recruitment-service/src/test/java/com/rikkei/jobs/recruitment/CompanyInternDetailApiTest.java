package com.rikkei.jobs.recruitment;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.client.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.mock.mockito.MockBean;

class CompanyInternDetailApiTest extends ApplicationIntegrationSupport {
  @MockBean InternshipProgressClient progress;
  @MockBean IdentityCandidateClient identities;

  @AfterEach
  void cleanup() {
    jdbc.update("DELETE FROM recruitment.internship_placements");
  }

  UUID placement;

  @BeforeEach
  void place() throws Exception {
    UUID application = apply();
    placement = UUID.randomUUID();
    jdbc.update("UPDATE recruitment.applications SET status='HIRED' WHERE id=?", application);
    jdbc.update(
        "INSERT INTO"
            + " recruitment.internship_placements(id,job_id,user_id,application_id,batch_id,status,placed_by,placed_at)"
            + " VALUES (?,?,?,?,'PM-A','PLACED',?,CURRENT_TIMESTAMP)",
        placement,
        job,
        user,
        application,
        UUID.randomUUID());
    when(identities.get(user))
        .thenReturn(new CandidateIdentity(user, "Candidate", "candidate@test.local"));
  }

  String url() {
    return "/companies/me/interns/" + user;
  }

  @Test
  void rejectsOtherCompanyAndCancelledBeforeCallingProfile() throws Exception {
    mvc.perform(
            get(url())
                .header("Authorization", token(UUID.randomUUID(), Role.HR, UUID.randomUUID())))
        .andExpect(status().isNotFound());
    verifyNoInteractions(progress);
    mvc.perform(get(url()).header("Authorization", candidate())).andExpect(status().isForbidden());
    mvc.perform(get(url())).andExpect(status().isUnauthorized());
    jdbc.update(
        "UPDATE recruitment.internship_placements SET"
            + " status='CANCELLED',cancelled_by=?,cancelled_at=CURRENT_TIMESTAMP WHERE id=?",
        UUID.randomUUID(),
        placement);
    mvc.perform(get(url()).header("Authorization", token(UUID.randomUUID(), Role.HR, company)))
        .andExpect(status().isNotFound());
    verifyNoInteractions(progress);
  }

  @Test
  void separatesMissingSnapshotAndDependencyFailure() throws Exception {
    String bearer = token(UUID.randomUUID(), Role.HR, company);
    when(progress.detail(user, "PM-A", 1, 20))
        .thenReturn(new InternshipProgressClient.Detail(false, null));
    mvc.perform(get(url()).header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.progressStatus").value("NOT_SYNCED"))
        .andExpect(jsonPath("$.progress").isEmpty());
    when(progress.detail(user, "PM-A", 1, 20))
        .thenThrow(
            new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(
                503, "EXTERNAL_UNAVAILABLE", "down"));
    mvc.perform(get(url()).header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.progressStatus").value("UNAVAILABLE"));
    doReturn(
            new InternshipProgressClient.Detail(
                true, json.readTree("{\"batchId\":\"PM-A\",\"finalScore\":null}")))
        .when(progress)
        .detail(user, "PM-A", 1, 20);
    mvc.perform(get(url()).header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.progressStatus").value("AVAILABLE"))
        .andExpect(jsonPath("$.progress.batchId").value("PM-A"));
    verify(progress, times(3)).detail(user, "PM-A", 1, 20);
  }
}
