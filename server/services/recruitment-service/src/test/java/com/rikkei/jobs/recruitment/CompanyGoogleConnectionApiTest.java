package com.rikkei.jobs.recruitment;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.client.GoogleOAuthClient;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(properties={"app.recruitment.google-oauth.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "app.recruitment.google-oauth.key-id=test"})
class CompanyGoogleConnectionApiTest extends ApplicationIntegrationSupport {
    @org.springframework.beans.factory.annotation.Autowired javax.sql.DataSource testDataSource;
    @Test void concurrentFirstConnectionsCannotOverwriteEachOther() throws Exception {
        String authA=hr(),authB=token(UUID.randomUUID(),Role.HR,company);
        String stateA=authorize(authA,0,"CONNECT"),stateB=authorize(authB,0,"CONNECT");
        try(var blocker=testDataSource.getConnection();var executor=java.util.concurrent.Executors.newFixedThreadPool(2)){
            blocker.setAutoCommit(false);
            try {
                blocker.createStatement().execute("lock table recruitment.company_google_connections in share mode");
                var first=executor.submit(()->complete(authA,stateA).andReturn().getResponse().getStatus());
                var second=executor.submit(()->complete(authB,stateB).andReturn().getResponse().getStatus());
                long deadline=System.nanoTime()+java.time.Duration.ofSeconds(5).toNanos();
                int waiting=0;
                while(System.nanoTime()<deadline){
                    waiting=jdbc.queryForObject("select count(*) from pg_locks where relation='recruitment.company_google_connections'::regclass and mode='RowExclusiveLock' and not granted",Integer.class);
                    if(waiting==2)break;
                    Thread.sleep(10);
                }
                assertEquals(2,waiting,"Both initial inserts must have observed no connection row");
                blocker.commit();
                var statuses=new ArrayList<>(List.of(first.get(5,java.util.concurrent.TimeUnit.SECONDS),second.get(5,java.util.concurrent.TimeUnit.SECONDS)));
                Collections.sort(statuses);assertEquals(List.of(200,409),statuses);
                assertEquals(1,jdbc.queryForObject("select version from recruitment.company_google_connections where company_id=?",Integer.class,company));
            } finally {blocker.rollback();}
        }
    }
    static final String ROOT="/recruitment/companies/me/integrations/google";
    @MockBean GoogleOAuthClient google;
    UUID hrId=UUID.randomUUID();
    String hr(){return token(hrId,Role.HR,company);}
    @BeforeEach void configure() throws Exception {
        jdbc.update("delete from recruitment.google_oauth_attempts"); jdbc.update("delete from recruitment.company_google_connections");
        jdbc.update("delete from recruitment.google_oauth_audit");
        jdbc.update("update recruitment.google_oauth_settings set enabled=false,client_id=null,secret_cipher=null,revision=0,credential_generation=0 where id=1");
        mvc.perform(put("/recruitment/admin/integrations/google-oauth").header("Authorization",token(UUID.randomUUID(),Role.ADMIN,null))
            .contentType("application/json").content("{\"expectedRevision\":0,\"enabled\":true,\"clientId\":\"test-client\",\"clientSecret\":\"test-secret\"}")).andExpect(status().isOk());
        when(google.exchange(any(),any(),any(),any())).thenReturn(new GoogleOAuthClient.TokenResult("access","private-refresh",3600,"openid email https://www.googleapis.com/auth/meetings.space.created"));
        when(google.userInfo(any())).thenReturn(new GoogleOAuthClient.GoogleIdentity("google-a","recruiting-a@example.test",true));
    }
    String authorize(String auth,long version,String mode) throws Exception {
        String response=mvc.perform(post(ROOT+"/authorize").header("Authorization",auth).contentType("application/json")
            .content("{\"expectedVersion\":"+version+",\"mode\":\""+mode+"\",\"confirmReplace\":true}"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var node=json.readTree(response); assertTrue(node.get("authorizationUrl").asText().startsWith("https://accounts.google.com/"));
        return node.get("state").asText();
    }
    org.springframework.test.web.servlet.ResultActions complete(String auth,String state) throws Exception {
        return mvc.perform(post(ROOT+"/complete").header("Authorization",auth).contentType("application/json")
            .content(json.writeValueAsString(Map.of("code","one-time-code","state",state))));
    }
    @Test void connectsOnlyOwnCompanyAndNeverReturnsCredentials() throws Exception {
        String state=authorize(hr(),0,"CONNECT"); String response=complete(hr(),state).andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("recruiting-a@example.test")).andExpect(jsonPath("$.version").value(1))
            .andExpect(jsonPath("$.connectedAt").value("2030-01-01T00:00:00Z"))
            .andReturn().getResponse().getContentAsString();
        assertFalse(response.contains("private-refresh"));
        assertFalse(jdbc.queryForObject("select refresh_cipher from recruitment.company_google_connections where company_id=?",String.class,company).contains("private-refresh"));
        mvc.perform(get(ROOT).header("Authorization",token(UUID.randomUUID(),Role.HR,UUID.randomUUID())))
            .andExpect(status().isOk()).andExpect(jsonPath("$.email").isEmpty());
        complete(hr(),state).andExpect(status().isBadRequest());
    }
    @Test void wrongActorOrCompanyCannotConsumeAttempt() throws Exception {
        String state=authorize(hr(),0,"CONNECT");
        complete(token(UUID.randomUUID(),Role.HR,company),state).andExpect(status().isBadRequest());
        complete(token(hrId,Role.HR,UUID.randomUUID()),state).andExpect(status().isBadRequest());
        complete(hr(),state).andExpect(status().isOk());
    }
    @Test void deniedRolesCannotManageCompanyConnection() throws Exception {
        for(Role role:new Role[]{Role.ADMIN,Role.STAFF,Role.CANDIDATE}) {
            String auth=token(UUID.randomUUID(),role,company);
            mvc.perform(get(ROOT).header("Authorization",auth)).andExpect(status().isForbidden());
            mvc.perform(delete(ROOT).header("Authorization",auth).contentType("application/json").content("{\"expectedVersion\":0,\"confirm\":true}")).andExpect(status().isForbidden());
        }
    }
    @Test void expiresAttemptsAndRejectsStateWhenHrBecomesLocked() throws Exception {
        String state=authorize(hr(),0,"CONNECT"); when(clock.instant()).thenReturn(NOW.plusSeconds(601));
        complete(hr(),state).andExpect(status().isBadRequest());
        when(clock.instant()).thenReturn(NOW); state=authorize(hr(),0,"CONNECT");
        when(hrAccounts.state(hrId,company)).thenReturn(com.rikkei.jobs.recruitment.client.HrAccountStatusClient.State.LOCKED);
        complete(hr(),state).andExpect(status().isUnauthorized());
    }
    @Test void competingHrAndConfigChangeCannotOverwrite() throws Exception {
        String first=authorize(hr(),0,"CONNECT"),second=authorize(hr(),0,"CONNECT");
        complete(hr(),first).andExpect(status().isOk()); complete(hr(),second).andExpect(status().isConflict());
        String stale=authorize(hr(),1,"REPLACE");
        mvc.perform(put("/recruitment/admin/integrations/google-oauth").header("Authorization",token(UUID.randomUUID(),Role.ADMIN,null))
            .contentType("application/json").content("{\"expectedRevision\":1,\"enabled\":true,\"clientId\":\"new-client\",\"clientSecret\":\"new-secret\"}")).andExpect(status().isOk());
        complete(hr(),stale).andExpect(status().isConflict());
    }
    @Test void failedReplacementKeepsExistingConnection() throws Exception {
        complete(hr(),authorize(hr(),0,"CONNECT")).andExpect(status().isOk());
        String attempt=authorize(hr(),1,"REPLACE");
        when(google.exchange(any(),any(),any(),any())).thenReturn(new GoogleOAuthClient.TokenResult("access",null,3600));
        complete(hr(),attempt).andExpect(status().isServiceUnavailable());
        mvc.perform(get(ROOT).header("Authorization",hr())).andExpect(status().isOk()).andExpect(jsonPath("$.email").value("recruiting-a@example.test"))
            .andExpect(jsonPath("$.version").value(1));
    }
    @Test void sameGoogleAccountCannotBeBoundToTwoCompaniesAndDisconnectIsVersioned() throws Exception {
        complete(hr(),authorize(hr(),0,"CONNECT")).andExpect(status().isOk());
        String other=token(UUID.randomUUID(),Role.HR,UUID.randomUUID());
        complete(other,authorize(other,0,"CONNECT")).andExpect(status().isConflict());
        mvc.perform(delete(ROOT).header("Authorization",hr()).contentType("application/json").content("{\"expectedVersion\":0,\"confirm\":true}")).andExpect(status().isConflict());
        mvc.perform(delete(ROOT).header("Authorization",hr()).contentType("application/json").content("{\"expectedVersion\":1,\"confirm\":true}")).andExpect(status().isNoContent());
        complete(other,authorize(other,0,"CONNECT")).andExpect(status().isOk());
    }
    @Test void rejectsUnverifiedIdentityWithoutSavingConnection() throws Exception {
        when(google.userInfo(any())).thenReturn(new GoogleOAuthClient.GoogleIdentity("google-a","a@example.test",false));
        complete(hr(),authorize(hr(),0,"CONNECT")).andExpect(status().isServiceUnavailable());
        assertEquals(0,jdbc.queryForObject("select count(*) from recruitment.company_google_connections where status='CONNECTED'",Integer.class));
    }
    @Test void refusesPartialMeetPermission() throws Exception {
        when(google.exchange(any(),any(),any(),any())).thenReturn(new GoogleOAuthClient.TokenResult("access","refresh",3600,"openid email"));
        complete(hr(),authorize(hr(),0,"CONNECT")).andExpect(status().isServiceUnavailable());
        assertEquals(0,jdbc.queryForObject("select count(*) from recruitment.company_google_connections where status='CONNECTED'",Integer.class));
    }
    @Test void committedConnectionReturnsSuccessWithoutAnotherIdentityLookup() throws Exception {
        String state=authorize(hr(),0,"CONNECT");
        var active=com.rikkei.jobs.recruitment.client.HrAccountStatusClient.State.ACTIVE;
        when(hrAccounts.state(hrId,company)).thenReturn(active,active,active).thenThrow(
            new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(503,"IDENTITY_UNAVAILABLE","Identity unavailable"));
        complete(hr(),state).andExpect(status().isOk()).andExpect(jsonPath("$.email").value("recruiting-a@example.test"));
        assertEquals(1,jdbc.queryForObject("select count(*) from recruitment.company_google_connections where status='CONNECTED'",Integer.class));
    }
    @Test void platformDisableDoesNotPreventLocalDisconnect() throws Exception {
        complete(hr(),authorize(hr(),0,"CONNECT")).andExpect(status().isOk());
        jdbc.update("update recruitment.google_oauth_settings set enabled=false where id=1");
        mvc.perform(get(ROOT).header("Authorization",hr())).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PLATFORM_DISABLED")).andExpect(jsonPath("$.canDisconnect").value(true));
        mvc.perform(delete(ROOT).header("Authorization",hr()).contentType("application/json").content("{\"expectedVersion\":1,\"confirm\":true}")).andExpect(status().isNoContent());
        mvc.perform(get(ROOT).header("Authorization",hr())).andExpect(status().isOk()).andExpect(jsonPath("$.canDisconnect").value(false));
    }
}
