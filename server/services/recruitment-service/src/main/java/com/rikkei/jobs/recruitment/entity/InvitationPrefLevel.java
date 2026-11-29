package com.rikkei.jobs.recruitment.entity;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;

/** Một cấp độ JD mà ứng viên còn muốn nhận lời mời. Không có dòng nào nghĩa là nhận tất cả. */
@Entity
@Table(name = "invitation_pref_levels", schema = "recruitment")
@IdClass(InvitationPrefLevelId.class)
@Getter @Setter @NoArgsConstructor
public class InvitationPrefLevel {
    @Id @Column(name="user_id", nullable=false) private UUID userId;
    @Id @Column(nullable=false, length=20) private String level;
}
