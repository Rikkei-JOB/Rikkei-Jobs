package com.rikkei.jobs.ai.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** AI-03: một câu hỏi của phiên luyện; answer..suggestion trống cho tới khi ứng viên trả lời. */
@Entity
@Table(name = "practice_questions")
@Getter
@Setter
@NoArgsConstructor
public class PracticeQuestion {

    public enum Type { TECH, BEHAVIOR }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "practice_id")
    private UUID practiceId;

    @Column(name = "q_order")
    private int order;

    private String question;

    @Enumerated(EnumType.STRING)
    private Type type;

    private String answer;

    private Integer score;

    private String feedback;

    private String suggestion;
}
