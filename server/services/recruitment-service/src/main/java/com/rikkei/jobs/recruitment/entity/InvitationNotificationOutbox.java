package com.rikkei.jobs.recruitment.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

/** DN-03: hàng chờ gửi email lời mời. Chỉ giữ user_id, email tra từ identity lúc gửi. */
@Entity
@Table(name = "invitation_notification_outbox", schema = "recruitment")
@Getter @Setter @NoArgsConstructor
public class InvitationNotificationOutbox {
    @Id private UUID id;
    @Column(name="invitation_id", nullable=false) private UUID invitationId;
    @Column(name="user_id", nullable=false) private UUID userId;
    @Column(nullable=false, length=20) private String status;
    @Column(nullable=false) private int attempts;
    @Column(name="next_attempt_at", nullable=false) private Instant nextAttemptAt;
    @Column(name="lease_until") private Instant leaseUntil;
    @Column(name="created_at", nullable=false) private Instant createdAt;
    @Column(name="sent_at") private Instant sentAt;
}
