package com.rikkei.jobs.profile;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class PublicInternshipDetailApiTest extends InternshipDetailApiTest {
  @Test
  void tokenRespectsVisibilityAndNeverReturnsPrivateIdentity() throws Exception {
    String token = "tt03-" + UUID.randomUUID();
    jdbc.update(
        "INSERT INTO profile.cvs(id,user_id,name,template,public_token,created_at,updated_at)"
            + " VALUES (?,?,'CV','RIKKEI',?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
        UUID.randomUUID(),
        owner,
        token);
    jdbc.update(
        "INSERT INTO"
            + " profile.portfolio_projects(id,user_id,source,internship_id,name,visible,sort_order)"
            + " VALUES (?,?,'IOC',?,'Project',true,0)",
        UUID.randomUUID(),
        owner,
        id);
    jdbc.update(
        "UPDATE profile.candidate_profiles SET visibility='PUBLIC',consent_at=CURRENT_TIMESTAMP"
            + " WHERE user_id=?",
        owner);
    String url = "/profile/public/" + token + "/internships/" + id;
    var body =
        mvc.perform(get(url))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.tasks.total").value(1))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body).doesNotContain("mentorEmail", "userId", "lmsUserId", "mentor@example.test");
    mvc.perform(get("/profile/public/" + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.iocInternships.length()").value(1));
    jdbc.update("UPDATE profile.portfolio_projects SET visible=false WHERE user_id=?", owner);
    mvc.perform(get(url)).andExpect(status().isNotFound());
    jdbc.update("UPDATE profile.portfolio_projects SET visible=true WHERE user_id=?", owner);
    jdbc.update(
        "UPDATE profile.candidate_profiles SET visibility='PRIVATE' WHERE user_id=?", owner);
    mvc.perform(get(url)).andExpect(status().isNotFound());
    mvc.perform(get("/profile/public/" + token)).andExpect(jsonPath("$.visible").value(false));
    mvc.perform(get("/profile/public/invalid/internships/" + id)).andExpect(status().isNotFound());
  }
}
