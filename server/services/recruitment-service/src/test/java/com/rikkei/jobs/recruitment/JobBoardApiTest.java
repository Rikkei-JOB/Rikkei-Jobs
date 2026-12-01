package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.client.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.MockBean;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class JobBoardApiTest extends ApplicationIntegrationSupport {
    @MockBean IdentityCandidateClient identities;
    @MockBean JobMatchClient match;
    @Test void staffDetailIncludesSchedulesAndOfferButNoWorkflowActions() throws Exception {
        UUID id=apply(), round=UUID.randomUUID(), slot=UUID.randomUUID();
        when(identities.get(user)).thenReturn(new CandidateIdentity(user,"Candidate","a@example.test"));
        when(match.get(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.empty());
        jdbc.update("insert into recruitment.interview_rounds(id,application_id,round_no,name,interviewer_email,result,created_at) values(?,?,1,'Technical','hr@example.test','PENDING',?)",round,id,java.sql.Timestamp.from(NOW));
        jdbc.update("insert into recruitment.interview_slots(id,round_id,proposal_id,start_at,end_at,status,created_at) values(?,?,?,? ,?,'PICKED',?)",slot,round,UUID.randomUUID(),java.sql.Timestamp.from(NOW.plusSeconds(3600)),java.sql.Timestamp.from(NOW.plusSeconds(7200)),java.sql.Timestamp.from(NOW));
        jdbc.update("insert into recruitment.interview_schedules(id,round_id,slot_id,meet_url,status,candidate_id,candidate_email,interviewer_email,created_at) values(?,?,?,'https://meet.test','SCHEDULED',?,'a@example.test','hr@example.test',?)",UUID.randomUUID(),round,slot,user,java.sql.Timestamp.from(NOW));
        jdbc.update("insert into recruitment.offers(id,application_id,position,salary,start_date,work_location,response_deadline,status,created_at) values(?,?,'Engineer',10000000,'2030-02-01','Hanoi',?,'SENT',?)",UUID.randomUUID(),id,java.sql.Timestamp.from(NOW.plusSeconds(3600)),java.sql.Timestamp.from(NOW));
        mvc.perform(get("/recruitment/applications/{id}",id).header("Authorization",token(UUID.randomUUID(),Role.STAFF,null)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.rounds[0].schedule.status").value("SCHEDULED"))
            .andExpect(jsonPath("$.offer.position").value("Engineer")).andExpect(jsonPath("$.allowedTransitions").isEmpty());
    }
    @Test void emptyBoardChecksJobOwnershipAndKeepsSixColumns() throws Exception {
        mvc.perform(get("/recruitment/jobs/{id}/board", job)
            .header("Authorization", token(UUID.randomUUID(), Role.HR, company)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.columns.length()").value(6))
            .andExpect(jsonPath("$.columns[0].count").value(0))
            .andExpect(jsonPath("$.readOnly").value(false));
        mvc.perform(get("/recruitment/jobs/{id}/board", job)
            .header("Authorization", token(UUID.randomUUID(), Role.HR, UUID.randomUUID())))
            .andExpect(status().isNotFound());
        verifyNoInteractions(identities);
    }
    @Test void staffBoardIsReadonlyAndCandidateIsForbidden() throws Exception {
        mvc.perform(get("/recruitment/jobs/{id}/board", job)
            .header("Authorization", token(UUID.randomUUID(), Role.STAFF, null)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.readOnly").value(true));
        mvc.perform(get("/recruitment/jobs/{id}/board", job).header("Authorization", candidate()))
            .andExpect(status().isForbidden());
    }
    @Test void membershipRequiresBothJwtRoleAndInternalKey() throws Exception {
        apply();
        String body = json.writeValueAsString(Map.of("jobId", job, "userIds", List.of(user, UUID.randomUUID())));
        mvc.perform(post("/internal/applications/members").header("Authorization", token(UUID.randomUUID(), Role.STAFF, null))
            .header("X-Internal-Key", "dev-internal-key").contentType("application/json").content(body))
            .andExpect(status().isOk()).andExpect(jsonPath("$.userIds.length()").value(1))
            .andExpect(jsonPath("$.userIds[0]").value(user.toString()));
        mvc.perform(post("/internal/applications/members").header("Authorization", token(UUID.randomUUID(), Role.STAFF, null))
            .contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/applications/members").header("Authorization", candidate())
            .header("X-Internal-Key", "dev-internal-key").contentType("application/json").content(body))
            .andExpect(status().isForbidden());
    }
}
