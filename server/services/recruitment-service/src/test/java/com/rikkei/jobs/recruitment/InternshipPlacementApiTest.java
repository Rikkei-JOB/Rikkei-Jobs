package com.rikkei.jobs.recruitment;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.MockBean;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class InternshipPlacementApiTest extends ApplicationIntegrationSupport {
    @MockBean InternshipJobClient internshipJobs;
    @MockBean InternshipPmClient pm;
    @MockBean LmsIdentityClient lms;
    @Test void companyInternsAreScopedAndDemandsCountWaitingHires() throws Exception {
        UUID id=apply();jdbc.update("update recruitment.applications set status='HIRED' where id=?",id);
        var context=new InternshipJobClient.Context(job,company,"A","IOC","INTERNSHIP","APPROVED",null,12);
        when(internshipJobs.demands(1,20)).thenReturn(new InternshipJobClient.ContextPage(List.of(context),1,1,20));
        String staff=token(UUID.randomUUID(),Role.STAFF,null);
        mvc.perform(get("/staff/internship-demands").header("Authorization",staff))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].waitingCandidateCount").value(1));
        mvc.perform(get("/companies/me/interns").header("Authorization",token(UUID.randomUUID(),Role.HR,UUID.randomUUID())))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/staff/internship-demands").header("Authorization",candidate())).andExpect(status().isForbidden());
    }
    @Test void requiresHiredAndRecordsPlacementOnlyAfterPmSuccess() throws Exception {
        UUID id=apply();
        when(internshipJobs.get(job)).thenReturn(new InternshipJobClient.Context(job,company,"A","IOC","INTERNSHIP","APPROVED",null,12));
        when(lms.lmsUserId(user)).thenReturn("lms-sv-002");
        String body=json.writeValueAsString(Map.of("jobId",job,"userId",user,"batchId","IOC-12"));
        String staff=token(UUID.randomUUID(),Role.STAFF,null);
        mvc.perform(post("/staff/internship-placements").header("Authorization",staff)
            .contentType("application/json").content(body)).andExpect(status().isConflict());
        jdbc.update("update recruitment.applications set status='HIRED' where id=?",id);
        try {
            doThrow(new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(503,"EXTERNAL_UNAVAILABLE","down"))
                .when(pm).ensureMember("IOC-12","lms-sv-002");
            mvc.perform(post("/staff/internship-placements").header("Authorization",staff)
                .contentType("application/json").content(body)).andExpect(status().isServiceUnavailable());
            org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("select count(*) from recruitment.internship_placements",Long.class)).isZero();
            doNothing().when(pm).ensureMember("IOC-12","lms-sv-002");
            mvc.perform(post("/staff/internship-placements").header("Authorization",staff)
                .contentType("application/json").content(body)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(user.toString())).andExpect(jsonPath("$.status").value("PLACED"));
        } finally {jdbc.update("delete from recruitment.internship_placements");}
    }
}
