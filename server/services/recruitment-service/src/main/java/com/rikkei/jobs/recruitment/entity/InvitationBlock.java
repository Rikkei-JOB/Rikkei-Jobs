package com.rikkei.jobs.recruitment.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

/** Ứng viên không nhận lời mời từ công ty này nữa. HR không bao giờ thấy bản ghi này. */
@Entity
@Table(name = "invitation_blocks", schema = "recruitment")
@IdClass(InvitationBlockId.class)
@Getter @Setter @NoArgsConstructor
public class InvitationBlock {
    @Id @Column(name="user_id", nullable=false) private UUID userId;
    @Id @Column(name="company_id", nullable=false) private UUID companyId;
    @Column(name="created_at", nullable=false) private Instant createdAt;
}
