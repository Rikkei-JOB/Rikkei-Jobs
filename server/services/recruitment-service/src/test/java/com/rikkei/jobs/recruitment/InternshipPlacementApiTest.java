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
    @MockBean IdentityCandidateClient candidateNames;
    @MockBean InternshipProgressClient progress;
    @org.springframework.beans.factory.annotation.Autowired com.rikkei.jobs.recruitment.service.InternshipPlacementService placementService;
    @org.junit.jupiter.api.AfterEach void cleanupPlacements(){jdbc.update("delete from recruitment.internship_placements");}
    @Test void concurrentPlacementsAcrossJobsCreateOnlyOneActiveAssignment() throws Exception {
        UUID id=apply(), otherJob=UUID.randomUUID();
        jdbc.update("update recruitment.applications set status='HIRED' where id=?",id);
        jdbc.update("insert into recruitment.applications (id,job_id,user_id,company_id,job_title,company_name,cv_id,cv_snapshot_url,status,created_at,updated_at) select ?,?,user_id,company_id,job_title,company_name,cv_id,cv_snapshot_url,'HIRED',created_at,updated_at from recruitment.applications where id=?",UUID.randomUUID(),otherJob,id);
        when(internshipJobs.get(org.mockito.ArgumentMatchers.any())).thenAnswer(call->new InternshipJobClient.Context(call.getArgument(0),company,"A","IOC","INTERNSHIP","APPROVED",null,12));
        when(lms.lmsUserId(user)).thenReturn("lms-sv-002");
        var gate=new java.util.concurrent.CountDownLatch(1);
        var executor=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var results=new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
            for(UUID j:List.of(job,otherJob)) results.add(executor.submit(()->{
                gate.await();
                try {placementService.place(UUID.randomUUID(),j,user,"IOC-12");return true;}
                catch(com.rikkei.jobs.common.config.exception.ConflictException e){return false;}
            }));
            gate.countDown();int success=0;for(var r:results)if(r.get(15,java.util.concurrent.TimeUnit.SECONDS))success++;
            org.assertj.core.api.Assertions.assertThat(success).isEqualTo(1);
            org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("select count(*) from recruitment.internship_placements where status='PLACED'",Long.class)).isEqualTo(1);
        } finally {executor.shutdownNow();}
    }
    @Test void hrOnlySeesCompanyAssignmentsAndProgressFailureIsExplicit() throws Exception {
        UUID id=apply();jdbc.update("update recruitment.applications set status='HIRED' where id=?",id);
        when(internshipJobs.get(job)).thenReturn(new InternshipJobClient.Context(job,company,"A","IOC","INTERNSHIP","APPROVED",null,12));
        when(lms.lmsUserId(user)).thenReturn("lms-sv-002");
        when(candidateNames.getBatch(org.mockito.ArgumentMatchers.any())).thenReturn(Map.of(user,new CandidateIdentity(user,"Bình","binh@test.local")));
        when(progress.lookup(org.mockito.ArgumentMatchers.any())).thenThrow(new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(503,"EXTERNAL_UNAVAILABLE","down"));
        var placement=placementService.place(UUID.randomUUID(),job,user,"IOC-12");
        mvc.perform(get("/companies/me/interns").header("Authorization",token(UUID.randomUUID(),Role.HR,company)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].fullName").value("Bình"))
            .andExpect(jsonPath("$.items[0].progressStatus").value("UNAVAILABLE"))
            .andExpect(jsonPath("$.items[0].acceptedTaskCount").isEmpty());
        var key = new InternshipProgressClient.Key(user, "IOC-12");
        doReturn(Map.of(key, new InternshipProgressClient.Progress(user, "IOC-12", null, null, 0L, null, null, false)))
            .when(progress).lookup(List.of(key));
        mvc.perform(get("/companies/me/interns").header("Authorization",token(UUID.randomUUID(),Role.HR,company)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].progressStatus").value("NOT_SYNCED"))
            .andExpect(jsonPath("$.items[0].acceptedTaskCount").isEmpty());
        when(progress.lookup(List.of(key))).thenReturn(Map.of(key,
                new InternshipProgressClient.Progress(user, "IOC-12", "IOC", null, 0L, null, null, true)));
        mvc.perform(get("/companies/me/interns").header("Authorization",token(UUID.randomUUID(),Role.HR,company)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].progressStatus").value("AVAILABLE"))
            .andExpect(jsonPath("$.items[0].acceptedTaskCount").value(0));
        when(candidateNames.get(user)).thenReturn(new CandidateIdentity(user,"Bình","binh@test.local"));
        when(progress.detail(user, "IOC-12", 1, 20)).thenReturn(new InternshipProgressClient.Detail(false, null));
        mvc.perform(get("/companies/me/interns/{userId}", user)
            .header("Authorization",token(UUID.randomUUID(),Role.HR,company)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.progressStatus").value("NOT_SYNCED"));
        mvc.perform(get("/companies/me/interns").param("companyId",company.toString())
            .header("Authorization",token(UUID.randomUUID(),Role.HR,UUID.randomUUID())))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        placementService.cancel(UUID.randomUUID(),placement.getId());
        mvc.perform(get("/companies/me/interns").header("Authorization",token(UUID.randomUUID(),Role.HR,company)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
    }
    @Test void historyReturnsNamesAndFallsBackWhenBatchCatalogUnavailable() throws Exception {
        UUID application=apply();jdbc.update("update recruitment.applications set status='HIRED' where id=?",application);
        var context=new InternshipJobClient.Context(job,company,"Công ty A","Java IOC","INTERNSHIP","APPROVED",null,12);
        when(internshipJobs.get(job)).thenReturn(context);
        when(internshipJobs.lookup(List.of(job))).thenReturn(List.of(context));
        when(lms.lmsUserId(user)).thenReturn("lms-sv-002");
        when(candidateNames.getBatch(List.of(user))).thenAnswer(call->{
            org.assertj.core.api.Assertions.assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return Map.of(user,new CandidateIdentity(user,"Trần Thị Bình","binh@test.local"));
        });
        when(pm.batches()).thenReturn(List.of(new InternshipPmClient.BatchOption("IOC-12","IOC tháng 12")));
        var placement=placementService.place(UUID.randomUUID(),job,user,"IOC-12");
        String staff=token(UUID.randomUUID(),Role.STAFF,null);
        mvc.perform(get("/staff/internship-placements").param("status","PLACED").header("Authorization",staff))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(placement.getId().toString()))
            .andExpect(jsonPath("$.items[0].fullName").value("Trần Thị Bình"))
            .andExpect(jsonPath("$.items[0].jobTitle").value("Java IOC"))
            .andExpect(jsonPath("$.items[0].companyName").value("Công ty A"))
            .andExpect(jsonPath("$.items[0].batchName").value("IOC tháng 12"));
        placementService.cancel(UUID.randomUUID(),placement.getId());
        placementService.place(UUID.randomUUID(),job,user,"IOC-12");
        mvc.perform(get("/staff/internship-placements").header("Authorization",staff))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[1].fullName").value("Trần Thị Bình"));
        when(pm.batches()).thenThrow(new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(503,"EXTERNAL_UNAVAILABLE","down"));
        mvc.perform(get("/staff/internship-placements").header("Authorization",staff))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].batchName").value("IOC-12"));
        when(candidateNames.getBatch(List.of(user))).thenThrow(new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(503,"EXTERNAL_UNAVAILABLE","down"));
        mvc.perform(get("/staff/internship-placements").header("Authorization",staff)).andExpect(status().isServiceUnavailable());
    }
    @Test void forwardsSearchToCompanyServiceAndValidatesLength() throws Exception {
        when(internshipJobs.demands(1,20,"Java & Spring")).thenReturn(new InternshipJobClient.ContextPage(List.of(),0,1,20));
        String staff=token(UUID.randomUUID(),Role.STAFF,null);
        mvc.perform(get("/staff/internship-demands").param("q"," Java & Spring ").header("Authorization",staff))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        verify(internshipJobs).demands(1,20,"Java & Spring");
        mvc.perform(get("/staff/internship-demands").param("q","x".repeat(201)).header("Authorization",staff)).andExpect(status().isBadRequest());
    }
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
