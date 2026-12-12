package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.GoogleMeetApi;
import com.rikkei.jobs.recruitment.service.MeetRoomProvisioningStore;
import com.rikkei.jobs.recruitment.service.MeetRoomProvisioningStore.State;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

class MeetRoomProvisioningStoreTest extends ApplicationIntegrationSupport {
    @Autowired PlatformTransactionManager manager;
    @Autowired org.springframework.boot.autoconfigure.jdbc.DataSourceProperties dataSourceProperties;
    MeetRoomProvisioningStore store;
    final GoogleMeetApi.Space space = new GoogleMeetApi.Space("spaces/test", "https://meet.google.com/abc-defg-hij");
    @BeforeEach void setupStore() {
        jdbc.update("delete from recruitment.meet_room_provisions");
        store = new MeetRoomProvisioningStore(dataSourceProperties);
    }
    @AfterEach void closeStore() { store.close(); }
    @Test void readySurvivesOuterRollbackAndIsReused() {
        UUID slot = UUID.randomUUID();
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            var claim = store.claim(slot); assertEquals(State.CREATING, claim.state());
            store.ready(slot, claim.attemptId(), space); tx.setRollbackOnly();
        });
        assertEquals(space.meetingUri(), store.findReady(slot).orElseThrow());
        assertEquals(State.READY, store.claim(slot).state());
        assertEquals(1, jdbc.queryForObject("select count(*) from recruitment.meet_room_provisions", Integer.class));
    }
    @Test void invalidManualRecoveryCannotBecomeReady() {
        UUID slot = UUID.randomUUID(); store.claim(slot);
        for (String url : new String[]{"https://attacker.example/meeting", "https://meet.google.com/typo", "http://meet.google.com/abc-defg-hij"}) {
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> jdbc.update(
                "update recruitment.meet_room_provisions set status='READY',space_name='spaces/test',meet_url=? where slot_id=?", url, slot));
        }
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> jdbc.update(
            "update recruitment.meet_room_provisions set status='READY',space_name='wrong/name',meet_url='https://meet.google.com/abc-defg-hij' where slot_id=?", slot));
    }
    @Test void onlyOneConcurrentCallerOwnsTheClaim() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            UUID slot = UUID.randomUUID(); var start = new CountDownLatch(1);
            Callable<Boolean> work = () -> {
                start.await();
                try { return store.claim(slot).state() == State.CREATING; }
                catch (MeetRoomProvisioningStore.Unavailable ex) { return false; }
            };
            var first = executor.submit(work); var second = executor.submit(work); start.countDown();
            assertNotEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
        }
    }
    @Test void expiredClaimBecomesUnknownWithoutAllowingAnotherCreate() {
        UUID slot = UUID.randomUUID(); store.claim(slot);
        assertThrows(MeetRoomProvisioningStore.Unavailable.class, () -> store.claim(slot));
        jdbc.update("update recruitment.meet_room_provisions set updated_at=clock_timestamp()-interval '121 seconds' where slot_id=?", slot);
        assertThrows(MeetRoomProvisioningStore.Unavailable.class, () -> store.claim(slot));
        assertEquals("UNKNOWN", jdbc.queryForObject("select status from recruitment.meet_room_provisions where slot_id=?", String.class, slot));
        assertThrows(MeetRoomProvisioningStore.Unavailable.class, () -> store.claim(slot));
    }
    @Test void rejectedRequestCanRetryButUnknownCannot() {
        UUID slot = UUID.randomUUID(); var first = store.claim(slot);
        store.fail(slot, first.attemptId(), false);
        var second = store.claim(slot); assertNotEquals(first.attemptId(), second.attemptId());
        store.fail(slot, second.attemptId(), true);
        assertThrows(MeetRoomProvisioningStore.Unavailable.class, () -> store.claim(slot));
    }
    @Test void staleAttemptCannotOverwriteRecovery() {
        UUID slot = UUID.randomUUID(); var first = store.claim(slot);
        store.fail(slot, first.attemptId(), false); var second = store.claim(slot);
        assertThrows(RuntimeException.class, () -> store.ready(slot, first.attemptId(), space));
        assertThrows(RuntimeException.class, () -> store.fail(slot, first.attemptId(), true));
        store.ready(slot, second.attemptId(), space);
        assertThrows(RuntimeException.class, () -> store.fail(slot, second.attemptId(), false));
        assertEquals(space.meetingUri(), store.findReady(slot).orElseThrow());
    }
    @Test void lostReadyWriteLeavesClaimBlockedUntilReconciliation() {
        UUID slot = UUID.randomUUID(); var claim = store.claim(slot);
        assertThrows(RuntimeException.class, () -> store.ready(slot, claim.attemptId(), new GoogleMeetApi.Space(null, null)));
        assertEquals("CREATING", jdbc.queryForObject("select status from recruitment.meet_room_provisions where slot_id=?", String.class, slot));
        assertThrows(MeetRoomProvisioningStore.Unavailable.class, () -> store.claim(slot));
    }
}
