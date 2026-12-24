package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.recruitment.client.IdentityCandidateClient;
import com.rikkei.jobs.recruitment.repository.JobInvitationRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * DN-03: gửi email lời mời theo đúng cách ApplicationStatusOutboxWorker đang làm — thuê hàng, tối đa 5 lần thử,
 * at-least-once. Email người nhận tra từ identity lúc gửi, nên ứng viên đổi email thì thư vẫn tới đúng chỗ.
 */
@Component
@Slf4j
public class InvitationOutboxWorker {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final JobInvitationRepository invitations;
    private final IdentityCandidateClient identities;
    private final InvitationMailSender sender;
    private final Clock clock;
    private final boolean enabled;

    private record Claimed(UUID id, UUID invitationId, UUID userId, int attempt, Instant leaseUntil) {}

    public InvitationOutboxWorker(JdbcTemplate jdbc, PlatformTransactionManager manager,
        JobInvitationRepository invitations, IdentityCandidateClient identities,
        InvitationMailSender sender, Clock clock,
        @Value("${app.recruitment.outbox-enabled:true}") boolean enabled) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(manager);
        this.invitations = invitations;
        this.identities = identities;
        this.sender = sender;
        this.clock = clock;
        this.enabled = enabled;
    }

    @Scheduled(fixedDelayString = "${app.recruitment.outbox-delay-ms:10000}")
    public void scheduledDispatch() {
        if (enabled) {
            dispatchBatch();
        }
    }

    public int dispatchBatch() {
        int processed = 0;
        for (int i = 0; i < 20; i++) {
            var row = claim();
            if (row == null) {
                break;
            }
            try {
                var invitation = invitations.findById(row.invitationId()).orElseThrow();
                var candidate = identities.get(row.userId());
                sender.send(row.id(), candidate.email(), invitation);
                jdbc.update("""
                    update recruitment.invitation_notification_outbox
                    set status='SENT', sent_at=?, lease_until=null
                    where id=? and status='PROCESSING' and attempts=? and lease_until=?
                    """, Timestamp.from(clock.instant()), row.id(), row.attempt(),
                    Timestamp.from(row.leaseUntil()));
            } catch (RuntimeException ex) {
                int[] waits = {60, 300, 900, 3600};
                boolean failed = row.attempt() >= 5;
                var next = clock.instant().plusSeconds(failed ? 0 : waits[row.attempt() - 1]);
                jdbc.update("""
                    update recruitment.invitation_notification_outbox
                    set status=?, next_attempt_at=?, lease_until=null
                    where id=? and status='PROCESSING' and attempts=? and lease_until=?
                    """, failed ? "FAILED" : "PENDING", Timestamp.from(next), row.id(),
                    row.attempt(), Timestamp.from(row.leaseUntil()));
                log.warn("Invitation notification {} attempt {} failed; status {}", row.id(), row.attempt(),
                    failed ? "FAILED" : "PENDING");
            }
            processed++;
        }
        return processed;
    }

    private Claimed claim() {
        return transactions.execute(status -> {
            var now = clock.instant();
            // Lần thử thứ năm mà chết giữa chừng thì kết thúc hẳn sau khi hết hạn thuê, không sang lần sáu.
            jdbc.update("""
                update recruitment.invitation_notification_outbox
                set status='FAILED', lease_until=null
                where status='PROCESSING' and lease_until<=? and attempts>=5
                """, Timestamp.from(now));
            var rows = jdbc.query("""
                select id, invitation_id, user_id, attempts
                from recruitment.invitation_notification_outbox
                where (status='PENDING' and next_attempt_at<=?)
                   or (status='PROCESSING' and lease_until<=? and attempts<5)
                order by created_at, id limit 1 for update skip locked
                """, (rs, index) -> new Claimed(rs.getObject("id", UUID.class),
                    rs.getObject("invitation_id", UUID.class), rs.getObject("user_id", UUID.class),
                    rs.getInt("attempts") + 1, now.plusSeconds(60)),
                Timestamp.from(now), Timestamp.from(now));
            if (rows.isEmpty()) {
                return null;
            }
            var row = rows.getFirst();
            jdbc.update("""
                update recruitment.invitation_notification_outbox
                set status='PROCESSING', attempts=?, lease_until=? where id=?
                """, row.attempt(), Timestamp.from(row.leaseUntil()), row.id());
            return row;
        });
    }
}
