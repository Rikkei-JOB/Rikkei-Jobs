package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.recruitment.client.GoogleMeetApi;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

public final class MeetRoomProvisioningStore {
    public enum State { CREATING, READY, UNKNOWN, FAILED }
    public record Claim(State state, UUID attemptId, String meetUrl) {}
    public static final class Unavailable extends RecruitmentDependencyException {
        public Unavailable(boolean unknown) {
            super(503, "MEET_UNAVAILABLE", unknown
                ? "Chưa xác định được kết quả tạo phòng. Vui lòng liên hệ HR để kiểm tra."
                : "Phòng phỏng vấn đang được tạo. Vui lòng chờ và tải lại.");
        }
    }
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public MeetRoomProvisioningStore(JdbcTemplate jdbc, PlatformTransactionManager manager) {
        this.jdbc = jdbc; this.tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Optional<String> findReady(UUID slotId) {
        return jdbc.queryForList("select meet_url from recruitment.meet_room_provisions where slot_id=? and status='READY'",
            String.class, slotId).stream().findFirst();
    }

    public Claim claim(UUID slotId) {
        Claim result = tx.execute(status -> {
            UUID attempt = UUID.randomUUID();
            int inserted = jdbc.update("""
                insert into recruitment.meet_room_provisions(slot_id,provider,status,attempt_id)
                values (?,'google','CREATING',?) on conflict(slot_id) do nothing
                """, slotId, attempt);
            if (inserted == 1) return new Claim(State.CREATING, attempt, null);
            var row = jdbc.queryForMap("""
                select *, updated_at < clock_timestamp()-interval '120 seconds' as expired
                from recruitment.meet_room_provisions where slot_id=? for update
                """, slotId);
            State state = State.valueOf((String) row.get("status"));
            if (state == State.READY) return new Claim(state, (UUID) row.get("attempt_id"), (String) row.get("meet_url"));
            if (state == State.FAILED) {
                jdbc.update("""
                    update recruitment.meet_room_provisions set status='CREATING',attempt_id=?,
                    updated_at=clock_timestamp(),space_name=null,meet_url=null where slot_id=?
                    """, attempt, slotId);
                return new Claim(State.CREATING, attempt, null);
            }
            if (state == State.CREATING && Boolean.TRUE.equals(row.get("expired"))) {
                jdbc.update("update recruitment.meet_room_provisions set status='UNKNOWN',updated_at=clock_timestamp() where slot_id=?", slotId);
                state = State.UNKNOWN;
            }
            return new Claim(state, null, null);
        });
        // Throw after commit so a stale CREATING -> UNKNOWN transition is not rolled back.
        if (result.attemptId() == null) throw new Unavailable(result.state() == State.UNKNOWN);
        return result;
    }

    public void ready(UUID slotId, UUID attemptId, GoogleMeetApi.Space space) {
        tx.executeWithoutResult(status -> requireUpdated(jdbc.update("""
            update recruitment.meet_room_provisions set status='READY',space_name=?,meet_url=?,updated_at=clock_timestamp()
            where slot_id=? and attempt_id=? and status='CREATING'
            """, space.name(), space.meetingUri(), slotId, attemptId)));
    }

    public void fail(UUID slotId, UUID attemptId, boolean uncertain) {
        tx.executeWithoutResult(status -> requireUpdated(jdbc.update("""
            update recruitment.meet_room_provisions set status=?,updated_at=clock_timestamp()
            where slot_id=? and attempt_id=? and status='CREATING'
            """, uncertain ? "UNKNOWN" : "FAILED", slotId, attemptId)));
    }

    private static void requireUpdated(int count) {
        if (count != 1) throw new Unavailable(true);
    }
}
