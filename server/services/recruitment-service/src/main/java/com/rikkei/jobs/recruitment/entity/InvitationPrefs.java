package com.rikkei.jobs.recruitment.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

/** Tuỳ chọn nhận lời mời của một ứng viên. Thiếu hàng nghĩa là chưa đặt gì, tức nhận bình thường. */
@Entity
@Table(name = "invitation_prefs", schema = "recruitment")
@Getter @Setter @NoArgsConstructor
public class InvitationPrefs {
    @Id @Column(name="user_id", nullable=false) private UUID userId;
    @Column(name="paused_until") private Instant pausedUntil;
    @Column(name="updated_at", nullable=false) private Instant updatedAt;
}
