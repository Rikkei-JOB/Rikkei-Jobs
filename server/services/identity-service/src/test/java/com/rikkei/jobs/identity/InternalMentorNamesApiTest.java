package com.rikkei.jobs.identity;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.identity.entity.User;
import org.junit.jupiter.api.Test;

class InternalMentorNamesApiTest extends InternalUserApiTest {
  @Test
  void returnsNamesOnlyForMentorsAndRequiresInternalKey() throws Exception {
    var mentor = new User();
    mentor.setEmail("mentor@test.local");
    mentor.setFullName("Nguyễn Minh");
    mentor.setRole(Role.MENTOR);
    users.saveAndFlush(mentor);
    var candidate = new User();
    candidate.setEmail("candidate@test.local");
    candidate.setFullName("Candidate");
    candidate.setRole(Role.CANDIDATE);
    users.saveAndFlush(candidate);
    String body = "[\"mentor@test.local\",\"candidate@test.local\",\"unknown@test.local\"]";
    mvc.perform(post("/internal/users/mentor-names").contentType("application/json").content(body))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/internal/users/mentor-names")
                .header("X-Internal-Key", "test-key")
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].fullName").value("Nguyễn Minh"));
  }
}
