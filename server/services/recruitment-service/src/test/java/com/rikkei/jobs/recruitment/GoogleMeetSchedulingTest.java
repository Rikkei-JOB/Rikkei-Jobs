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
    "app.recruitment.google-meet.client-id=test-id", "app.recruitment.google-meet.client-secret=test-secret",
    "app.recruitment.google-meet.refresh-token=test-refresh"})
@Import(GoogleMeetSchedulingTest.GoogleBoundary.class)
class GoogleMeetSchedulingTest extends ApplicationIntegrationSupport {
    static final GoogleMeetStub google;
    static { try { google = new GoogleMeetStub(); } catch (Exception ex) { throw new ExceptionInInitializerError(ex); } }
    @TestConfiguration static class GoogleBoundary {
        @Bean @Primary GoogleMeetTokenClient stubToken(Clock clock) {
            return new GoogleMeetTokenClient(google.client(), "/token", "id", "secret", "refresh", clock);
        }
        @Bean @Primary GoogleMeetApi stubApi() { return new GoogleMeetApi(google.client(300)); }
    }
    @MockBean IdentityCandidateClient identities;
    @Autowired GoogleMeetRoomClient meet;
    @Autowired GoogleMeetTokenClient tokenClient;
    @Autowired MeetRoomProvisioningStore store;
    @Autowired PlatformTransactionManager manager;
    @Autowired InterviewLifecycleService lifecycle;
    @Autowired javax.sql.DataSource dataSource;
    UUID round, slot;
    @BeforeEach void setupRound() throws Exception {
        google.tokens.set(0); google.spaces.set(0); google.spaceStatus = 200; google.tokenStatus = 200;
        google.spaceBody = "{\"name\":\"spaces/test-space\",\"meetingUri\":\"https://meet.google.com/abc-defg-hij\"}";
        google.tokenBody = "{\"access_token\":\"test-access\",\"expires_in\":3600}";
        google.beforeSpace = () -> {}; tokenClient.invalidate();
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
        google.tokenStatus = 400; tokenClient.invalidate();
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
            var first = executor.submit(() -> meet.create(slot, "Technical", NOW, NOW.plusSeconds(1800)));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            assertThrows(MeetRoomProvisioningStore.Unavailable.class, () -> meet.create(slot, "Technical", NOW, NOW.plusSeconds(1800)));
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
        store.claim(slot);
        jdbc.update("update recruitment.meet_room_provisions set updated_at=clock_timestamp()-interval '121 seconds' where slot_id=?", slot);
        pick().andExpect(status().isServiceUnavailable());
        assertEquals(0, google.spaces.get()); assertEquals(0, confirmations());
    }
}
