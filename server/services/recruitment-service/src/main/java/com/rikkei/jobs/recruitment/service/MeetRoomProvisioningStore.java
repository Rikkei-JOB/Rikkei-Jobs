package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.recruitment.client.GoogleMeetApi;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

public final class MeetRoomProvisioningStore implements AutoCloseable {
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
    private final HikariDataSource pool;

    public MeetRoomProvisioningStore(DataSourceProperties properties) {
        // Outer booking transactions can occupy every connection of the application pool.
        // Keep two independent connections for short durable claim/result transactions.
        pool = properties.initializeDataSourceBuilder().type(HikariDataSource.class).build();
        pool.setMaximumPoolSize(2); pool.setMinimumIdle(0); pool.setConnectionTimeout(5000);
        pool.setPoolName("google-meet-provisioning");
        this.jdbc = new JdbcTemplate(pool);
        this.tx = new TransactionTemplate(new DataSourceTransactionManager(pool));
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Optional<String> findReady(UUID slotId) {
        // Even this read must be isolated: otherwise Spring binds a provisioning connection
        // to the long outer booking transaction and exhausts the reserved pool.
        return tx.execute(status -> jdbc.queryForList(
            "select meet_url from recruitment.meet_room_provisions where slot_id=? and status='READY'",
            String.class, slotId).stream().findFirst());
    }

    public Claim claim(UUID slotId) {
        return claim(slotId,null);
    }
    public Claim claim(UUID slotId,CompanyGoogleConnectionService.Snapshot owner) {
        Claim result = tx.execute(status -> {
            UUID attempt = UUID.randomUUID();
            int inserted = jdbc.update("""
                insert into recruitment.meet_room_provisions(slot_id,provider,status,attempt_id,company_id,connection_id,config_generation,google_sub,legacy_unassigned)
                values (?,'google','CREATING',?,?,?,?,?,?) on conflict(slot_id) do nothing
                """, slotId,attempt,owner==null?null:owner.companyId(),owner==null?null:owner.connectionId(),
                owner==null?null:owner.settings().generation(),owner==null?null:owner.googleSub(),owner==null);
            if (inserted == 1) return new Claim(State.CREATING, attempt, null);
            var row = jdbc.queryForMap("""
                select *, updated_at < clock_timestamp()-interval '120 seconds' as expired
                from recruitment.meet_room_provisions where slot_id=? for update
                """, slotId);
            State state = State.valueOf((String) row.get("status"));
            if(owner!=null)checkOwner(row,owner);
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
    public Optional<String> findReady(UUID slotId,CompanyGoogleConnectionService.Snapshot owner) {
        return tx.execute(status->{
            var rows=jdbc.queryForList("select * from recruitment.meet_room_provisions where slot_id=?",slotId);
            if(rows.isEmpty())return Optional.empty();
            checkOwner(rows.getFirst(),owner);
            return "READY".equals(rows.getFirst().get("status"))?Optional.of((String)rows.getFirst().get("meet_url")):Optional.empty();
        });
    }
    private static void checkOwner(java.util.Map<String,Object> row,CompanyGoogleConnectionService.Snapshot owner){
        if(Boolean.TRUE.equals(row.get("legacy_unassigned"))||!owner.companyId().equals(row.get("company_id"))
            ||!owner.connectionId().equals(row.get("connection_id"))||row.get("config_generation")==null
            ||((Number)row.get("config_generation")).longValue()!=owner.settings().generation())
            throw new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(409,"GOOGLE_ROOM_OWNER_CHANGED",
                "Phòng thuộc kết nối Google cũ. Vui lòng liên hệ HR để đề xuất khung giờ mới.");
    }
    public void credentialRejected(CompanyGoogleConnectionService.Snapshot snapshot,java.time.Instant now){
        tx.executeWithoutResult(status->jdbc.update("""
            update recruitment.company_google_connections set status='RECONNECT_REQUIRED',version=version+1,updated_at=?
            where company_id=? and connection_id=? and version=? and status='CONNECTED'
            """,java.sql.Timestamp.from(now),snapshot.companyId(),snapshot.connectionId(),snapshot.version()));
    }
    @Override public void close() { pool.close(); }
}
