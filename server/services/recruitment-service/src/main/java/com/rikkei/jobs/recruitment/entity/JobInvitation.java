package com.rikkei.jobs.recruitment.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.*;

/** DN-03: lời mời HR gửi cho một ứng viên công khai hồ sơ. Tên công ty, tiêu đề JD, cấp độ và hạn nộp là ảnh chụp lúc mời. */
@Entity
@Table(name = "job_invitations", schema = "recruitment")
@Getter @Setter @NoArgsConstructor
public class JobInvitation {
    @Id private UUID id;
    @Column(name="job_id", nullable=false) private UUID jobId;
    @Column(name="user_id", nullable=false) private UUID userId;
    @Column(name="company_id", nullable=false) private UUID companyId;
    @Column(name="company_name", nullable=false, length=500) private String companyName;
    @Column(name="job_title", nullable=false, length=500) private String jobTitle;
    @Column(name="job_level", length=20) private String jobLevel;
    @Column(name="job_deadline") private LocalDate jobDeadline;
    @Column(nullable=false, length=500) private String message;
    @Column(name="match_score", nullable=false) private int matchScore;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=20) private InvitationStatus status;
    @Column(name="invited_by", nullable=false) private UUID invitedBy;
    @Column(name="application_id") private UUID applicationId;
    @Column(name="created_at", nullable=false) private Instant createdAt;
    @Column(name="responded_at") private Instant respondedAt;
}
