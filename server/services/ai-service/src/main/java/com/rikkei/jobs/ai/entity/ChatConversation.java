package com.rikkei.jobs.ai.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** AI-04: một hội thoại với trợ lý. INTERVIEW gắn với đúng một phiên {@link InterviewPractice}; CAREER thì jobId, practiceId trống. */
@Entity
@Table(name = "chat_conversations")
@Getter
@Setter
@NoArgsConstructor
public class ChatConversation {

    public enum Mode { CAREER, INTERVIEW }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    private String title;

    @Enumerated(EnumType.STRING)
    private Mode mode;

    @Column(name = "job_id")
    private UUID jobId;

    @Column(name = "practice_id")
    private UUID practiceId;

    @Column(name = "created_at")
    private Instant createdAt;
}
