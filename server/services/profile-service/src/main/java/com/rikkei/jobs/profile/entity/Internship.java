package com.rikkei.jobs.profile.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;

@Entity @Table(name = "internships")
@Getter @Setter @NoArgsConstructor
public class Internship {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "batch_id", nullable = false, length = 100) private String batchId;
    @Column(name = "batch_name") private String batchName;
    @Column(name = "group_name") private String groupName;
    @Column(name = "topic_name") private String topicName;
    @Column(name = "topic_code", length = 100) private String topicCode;
    @Column(name = "mentor_email") private String mentorEmail;
    @Column(name = "start_date") private LocalDate startDate;
    @Column(name = "end_date") private LocalDate endDate;
    @Column(name = "final_score", precision = 20, scale = 12) private BigDecimal finalScore;
    @Column(name = "synced_at", nullable = false) private Instant syncedAt;
}
