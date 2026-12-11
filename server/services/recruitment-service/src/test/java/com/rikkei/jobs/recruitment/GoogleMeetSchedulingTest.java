package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.service.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"app.recruitment.meet-provider=google",
    "app.recruitment.google-oauth.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "app.recruitment.google-oauth.key-id=test"})
@Import(GoogleMeetSchedulingTest.GoogleBoundary.class)
class GoogleMeetSchedulingTest extends ApplicationIntegrationSupport {
    @Test void fullOAuthAndBookingFlowUsesTwoCompanyAccountsOverRealHttp() throws Exception {
        UUID other=UUID.randomUUID();
        google.tokenResponder=form->{
            String suffix=form.contains("code=code-b")||form.contains("refresh-b")?"b":"a";
            return "{\"access_token\":\"approved-"+suffix+"\",\"refresh_token\":\"refresh-"+suffix+"\",\"expires_in\":3600,\"scope\":\"openid email https://www.googleapis.com/auth/meetings.space.created\"}";
        };
        google.server.createContext("/v1/userinfo",exchange->{
            String suffix="Bearer approved-b".equals(exchange.getRequestHeaders().getFirst("Authorization"))?"b":"a";
            byte[] body=("{\"sub\":\"google-consent-"+suffix+"\",\"email\":\"recruiting-"+suffix+"@example.test\",\"email_verified\":true}").getBytes();
            exchange.getResponseHeaders().add("Content-Type","application/json");exchange.sendResponseHeaders(200,body.length);
            exchange.getResponseBody().write(body);exchange.close();
        });
        try {
            UUID[] companies={company,other};
            for(int i=0;i<companies.length;i++){
                String auth=token(UUID.randomUUID(),Role.HR,companies[i]);
                String root="/recruitment/companies/me/integrations/google";
                String begin=mvc.perform(post(root+"/authorize").header("Authorization",auth).contentType("application/json")
                    .content("{\"expectedVersion\":"+(i==0?1:0)+",\"mode\":\""+(i==0?"REPLACE":"CONNECT")+"\",\"confirmReplace\":true}"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                String state=json.readTree(begin).get("state").asText();
                mvc.perform(post(root+"/complete").header("Authorization",auth).contentType("application/json")
                    .content(json.writeValueAsString(Map.of("code",i==0?"code-a":"code-b","state",state))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(i==0?"recruiting-a@example.test":"recruiting-b@example.test"));
            }
            pick().andExpect(status().isOk());assertEquals("Bearer approved-a",google.authorization);
            assertEquals(2,confirmations());
            company=other;user=UUID.randomUUID();job=UUID.randomUUID();
            when(jobs.getContext(job)).thenReturn(context("APPROVED",NOW.plusSeconds(3600),false));
            UUID app=apply();round=UUID.randomUUID();jdbc.update("update recruitment.applications set status='INTERVIEW' where id=?",app);
            jdbc.update("insert into recruitment.interview_rounds(id,application_id,round_no,name,interviewer_email,result,created_at) values(?,?,1,'Technical','hr-b@test.local','PENDING',?)",round,app,Timestamp.from(NOW));
            String proposal=mvc.perform(post("/recruitment/rounds/{r}/slots",round).header("Authorization",token(UUID.randomUUID(),Role.HR,company))
                .contentType("application/json").content("[{\"startAt\":\"2030-01-01T03:00:00Z\",\"endAt\":\"2030-01-01T03:30:00Z\"}]"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            slot=UUID.fromString(json.readTree(proposal).get("slots").get(0).get("id").asText());
            pick().andExpect(status().isOk());assertEquals("Bearer approved-b",google.authorization);
            assertEquals(2,google.spaces.get());assertEquals(4,google.tokens.get());assertEquals(4,confirmations());
        } finally {google.server.removeContext("/v1/userinfo");}
    }
    @Autowired com.rikkei.jobs.recruitment.config.GoogleOAuthCrypto crypto;
    void seedCompany(UUID owner,String subject,String refresh) {
        UUID connection=UUID.randomUUID();
        jdbc.update("delete from recruitment.company_google_connections where company_id=?",owner);
        jdbc.update("""
            insert into recruitment.company_google_connections(company_id,connection_id,google_sub,email,refresh_cipher,status,version,config_generation,connected_at,updated_at)
            values(?,?,?,?,?,'CONNECTED',1,1,?,?)
            """,owner,connection,subject,subject+"@example.test",crypto.encrypt(refresh,"connection:"+owner+":"+connection),Timestamp.from(NOW),Timestamp.from(NOW));
    }
    @Test void twoCompaniesUseDifferentAccountsAndNeverReuseEachOthersRoom() {
        UUID other=UUID.randomUUID();seedCompany(other,"google-other","refresh-other");
        google.tokenResponder=form->form.contains("refresh-other")
            ? "{\"access_token\":\"other-access\",\"expires_in\":3600}"
            : "{\"access_token\":\"company-access\",\"expires_in\":3600}";
        assertEquals("https://meet.google.com/abc-defg-hij",meet.create(company,slot,"Round",NOW,NOW.plusSeconds(1800)));
        assertEquals("Bearer company-access",google.authorization);
        assertEquals("https://meet.google.com/abc-defg-hij",meet.create(other,UUID.randomUUID(),"Round",NOW,NOW.plusSeconds(1800)));
        assertEquals("Bearer other-access",google.authorization);
        assertThrows(RuntimeException.class,()->meet.create(other,slot,"Round",NOW,NOW.plusSeconds(1800)));
        assertEquals(2,google.spaces.get());
    }
    @Test void disconnectDuringCreationPreservesOutcomeButDoesNotConfirmBooking() throws Exception {
        google.beforeSpace=()->jdbc.update("update recruitment.company_google_connections set status='DISCONNECTED',refresh_cipher=null,version=version+1 where company_id=?",company);
        pick().andExpect(status().isConflict());
        assertEquals(0,confirmations());
        assertEquals("READY",jdbc.queryForObject("select status from recruitment.meet_room_provisions where slot_id=?",String.class,slot));
    }
    @Test void noConnectionOrInvalidGrantDoesNotFallbackToSharedAccount() throws Exception {
        jdbc.update("update recruitment.company_google_connections set status='DISCONNECTED',refresh_cipher=null where company_id=?",company);
        pick().andExpect(status().isConflict());assertEquals(0,google.spaces.get());
        seedCompany(company,"google-company","refresh-company");
        google.tokenStatus=400;google.tokenBody="{\"error\":\"invalid_grant\"}";
        pick().andExpect(status().isServiceUnavailable());assertEquals(0,google.spaces.get());
        assertEquals("RECONNECT_REQUIRED",jdbc.queryForObject("select status from recruitment.company_google_connections where company_id=?",String.class,company));
    }
    static final GoogleMeetStub google;
    static { try { google = new GoogleMeetStub(); } catch (Exception ex) { throw new ExceptionInInitializerError(ex); } }
    @TestConfiguration static class GoogleBoundary {
        @Bean @Primary GoogleOAuthClient stubOAuth() { return new GoogleOAuthClient(google.client(),google.client()); }
        @Bean @Primary GoogleMeetApi stubApi() { return new GoogleMeetApi(google.client(300)); }
    }
    @MockBean IdentityCandidateClient identities;
    @Autowired GoogleMeetRoomClient meet;
    @Autowired CompanyGoogleConnectionService connections;
    @Autowired MeetRoomProvisioningStore store;
    @Autowired PlatformTransactionManager manager;
    @Autowired InterviewLifecycleService lifecycle;
    @Autowired javax.sql.DataSource dataSource;
    UUID round, slot;
    @BeforeEach void setupRound() throws Exception {
        google.tokens.set(0); google.spaces.set(0); google.spaceStatus = 200; google.tokenStatus = 200;
        google.spaceBody = "{\"name\":\"spaces/test-space\",\"meetingUri\":\"https://meet.google.com/abc-defg-hij\"}";
        google.tokenBody = "{\"access_token\":\"test-access\",\"expires_in\":3600}";
        google.beforeSpace = () -> {}; google.tokenResponder=null;
        jdbc.update("update recruitment.google_oauth_settings set enabled=true,client_id='id',secret_cipher=?,revision=1,credential_generation=1 where id=1",crypto.encrypt("secret","platform-google-oauth"));
        seedCompany(company,"google-company","refresh-company");
        when(identities.get(any())).thenAnswer(a -> new CandidateIdentity(a.getArgument(0), "Candidate", "candidate@test.local"));
        UUID app = apply(); round = UUID.randomUUID();
        jdbc.update("update recruitment.applications set status='INTERVIEW' where id=?", app);
        jdbc.update("insert into recruitment.interview_rounds(id,application_id,round_no,name,interviewer_email,result,created_at) values (?,?,1,'Technical','hr@test.local','PENDING',?)",
            round, app, Timestamp.from(NOW));
        var response = mvc.perform(post("/recruitment/rounds/{r}/slots", round)
            .header("Authorization", token(UUID.randomUUID(), Role.HR, company)).contentType("application/json")
            .content("[{\"startAt\":\"2030-01-01T02:00:00Z\",\"endAt\":\"2030-01-01T02:30:00Z\"}]"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        slot = UUID.fromString(json.readTree(response).get("slots").get(0).get("id").asText());
    }
    @AfterAll static void closeGoogle() { google.close(); }
    org.springframework.test.web.servlet.ResultActions pick() throws Exception {
        return mvc.perform(post("/recruitment/me/interviews/{r}/pick", round).header("Authorization", candidate())
            .contentType("application/json").content("{\"slotId\":\"" + slot + "\"}"));
    }
    int confirmations() {
        return jdbc.queryForObject("select count(*) from recruitment.interview_notification_outbox where type='CONFIRMATION'", Integer.class);
    }
    @Test void picksAndReusesTheSameRoomWithTwoEmailConfirmations() throws Exception {
        pick().andExpect(status().isOk()).andExpect(jsonPath("$.meetUrl").value("https://meet.google.com/abc-defg-hij"));
        pick().andExpect(status().isOk()); assertEquals(1, google.spaces.get()); assertEquals(2, confirmations());
        assertEquals("READY", jdbc.queryForObject("select status from recruitment.meet_room_provisions where slot_id=?", String.class, slot));
    }
    @Test void saturatedOuterPoolStillCreatesAndSavesOneRoom() throws Exception {
        var pool = dataSource.unwrap(com.zaxxer.hikari.HikariDataSource.class);
        long previous = pool.getConnectionTimeout(); pool.setConnectionTimeout(600);
        int callers = pool.getMaximumPoolSize();
        var entered = new CountDownLatch(callers);
        try (var executor = Executors.newFixedThreadPool(callers)) {
            var results = new ArrayList<Future<Integer>>();
            for (int i = 0; i < callers; i++) results.add(executor.submit(() ->
                new TransactionTemplate(manager).execute(tx -> {
                    jdbc.queryForObject("select 1", Integer.class); // Occupy every outer connection before pick.
                    entered.countDown();
                    try {
                        if (!entered.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Outer pool wasn't occupied");
                        return pick().andReturn().getResponse().getStatus();
                    } catch (Exception ex) { throw new RuntimeException(ex); }
                })));
            for (var result : results) assertEquals(200, result.get(10, TimeUnit.SECONDS));
            assertEquals(1, google.spaces.get()); assertEquals(2, confirmations());
        } finally { pool.setConnectionTimeout(previous); }
    }
    @Test void retriesBookingAfterRollbackWithoutCreatingAnotherSpace() throws Exception {
        jdbc.execute("create function recruitment.google_test_fail() returns trigger language plpgsql as $$ begin raise exception 'forced booking failure'; end $$");
        jdbc.execute("create trigger google_test_fail before insert on recruitment.interview_schedules for each row execute function recruitment.google_test_fail()");
        try {
            pick().andExpect(status().isInternalServerError());
            assertEquals(0, jdbc.queryForObject("select count(*) from recruitment.interview_schedules", Integer.class));
        }
        finally {
            jdbc.execute("drop trigger google_test_fail on recruitment.interview_schedules");
            jdbc.execute("drop function recruitment.google_test_fail()");
        }
        assertEquals(0, confirmations()); assertEquals(1, google.spaces.get());
        // A cached READY room is usable even if OAuth subsequently becomes unavailable.
        google.tokenStatus = 400;
        pick().andExpect(status().isOk()); assertEquals(1, google.spaces.get());
    }
    @Test void unknownOutcomeBlocksRepeatedCreationAndConfirmation() throws Exception {
        google.spaceStatus = 503;
        pick().andExpect(status().isServiceUnavailable());
        pick().andExpect(status().isServiceUnavailable());
        assertEquals(1, google.spaces.get()); assertEquals(0, confirmations());
        assertEquals("UNKNOWN", jdbc.queryForObject("select status from recruitment.meet_room_provisions where slot_id=?", String.class, slot));
    }
    @Test void malformedSuccessDoesNotConfirmOrRetry() throws Exception {
        google.spaceBody = "{}"; pick().andExpect(status().isServiceUnavailable());
        pick().andExpect(status().isServiceUnavailable()); assertEquals(1, google.spaces.get()); assertEquals(0, confirmations());
    }
    @Test void quotaRejectionAllowsANewUserAttempt() throws Exception {
        google.spaceStatus = 429; pick().andExpect(status().isServiceUnavailable()); assertEquals(0, confirmations());
        google.spaceStatus = 200; pick().andExpect(status().isOk()); assertEquals(2, google.spaces.get());
    }
    @Test void tokenFailureDoesNotLeaveACreatingClaim() throws Exception {
        google.tokenStatus = 400; pick().andExpect(status().isServiceUnavailable());
        assertEquals(0, google.spaces.get());
        assertEquals(0, jdbc.queryForObject("select count(*) from recruitment.meet_room_provisions", Integer.class));
        google.tokenStatus = 200; pick().andExpect(status().isOk());
    }
    @Test void unauthorizedInvalidatesTokenForNextAttemptOnly() throws Exception {
        google.spaceStatus = 401; pick().andExpect(status().isServiceUnavailable());
        assertEquals(1, google.spaces.get()); assertEquals(1, google.tokens.get());
        google.spaceStatus = 200; pick().andExpect(status().isOk()); assertEquals(2, google.tokens.get());
    }
    @Test void concurrentRequestsCannotCreateTwoSpaces() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        google.beforeSpace = () -> { entered.countDown(); try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); } };
        try (var executor = Executors.newSingleThreadExecutor()) {
            var first = executor.submit(() -> meet.create(company,slot, "Technical", NOW, NOW.plusSeconds(1800)));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            assertThrows(MeetRoomProvisioningStore.Unavailable.class, () -> meet.create(company,slot, "Technical", NOW, NOW.plusSeconds(1800)));
            release.countDown(); assertEquals("https://meet.google.com/abc-defg-hij", first.get(5, TimeUnit.SECONDS));
            assertEquals(1, google.spaces.get());
        } finally { release.countDown(); }
    }
    @Test void timeoutLeavesUnknownAndDoesNotRetry() throws Exception {
        var release = new CountDownLatch(1);
        google.beforeSpace = () -> { try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); } };
        try {
            pick().andExpect(status().isServiceUnavailable());
            pick().andExpect(status().isServiceUnavailable()); assertEquals(1, google.spaces.get()); assertEquals(0, confirmations());
        } finally { release.countDown(); }
    }
    @Test void cancelledSlotCannotReuseReadyRoomToBookAgain() throws Exception {
        pick().andExpect(status().isOk());
        new TransactionTemplate(manager).executeWithoutResult(tx -> lifecycle.cancelRound(round, NOW));
        pick().andExpect(status().isConflict()); assertEquals(1, google.spaces.get());
    }
    @Test void staleCreatingClaimDoesNotTriggerGoogleCall() throws Exception {
        store.claim(slot,connections.snapshot(company));
        jdbc.update("update recruitment.meet_room_provisions set updated_at=clock_timestamp()-interval '121 seconds' where slot_id=?", slot);
        pick().andExpect(status().isServiceUnavailable());
        assertEquals(0, google.spaces.get()); assertEquals(0, confirmations());
    }
}
