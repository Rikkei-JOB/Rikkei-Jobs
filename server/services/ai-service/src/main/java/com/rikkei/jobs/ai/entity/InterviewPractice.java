package com.rikkei.jobs.ai.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** AI-03: một phiên luyện phỏng vấn theo JD; câu hỏi ở {@link PracticeQuestion}. */
@Entity
@Table(name = "interview_practices")
@Getter
@Setter
@NoArgsConstructor
public class InterviewPractice {

    public enum Status { IN_PROGRESS, DONE }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "job_id")
    private UUID jobId;

    @Column(name = "job_title")
    private String jobTitle;

    @Enumerated(EnumType.STRING)
    private Status status;

    /** Trung bình điểm 5 câu, có khi kết thúc phiên. */
    @Column(name = "overall_score")
    private BigDecimal overallScore;

    private String summary;

    @Column(name = "created_at")
    private Instant createdAt;
}
