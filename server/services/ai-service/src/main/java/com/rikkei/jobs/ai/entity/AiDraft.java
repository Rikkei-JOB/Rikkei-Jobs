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
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** AI-02: một bản nháp AI viết cho phần Giới thiệu hoặc một dự án của CV. */
@Entity
@Table(name = "ai_drafts")
@Getter
@Setter
@NoArgsConstructor
public class AiDraft {

    public enum Section { SUMMARY, PROJECT }

    public enum Status { DRAFT, ACCEPTED, DISCARDED }

    public enum WarningType { SKILL, NUMBER }

    /** value: đúng đoạn chữ trong output, để giao diện tô vàng. */
    public record Warning(WarningType type, String value) {
    }

    /** Dữ kiện đã gửi mô hình; output chỉ được dùng những gì có trong evidence. */
    public record InputSnapshot(String targetPosition, List<String> emphasizedSkills, String evidence) {
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "cv_id")
    private UUID cvId;

    @Enumerated(EnumType.STRING)
    private Section section;

    @Column(name = "project_id")
    private UUID projectId;

    @Column(name = "target_job_id")
    private UUID targetJobId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "input_snapshot")
    private InputSnapshot inputSnapshot;

    private String output;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<Warning> warnings;

    @Enumerated(EnumType.STRING)
    private Status status;

    @Column(name = "created_at")
    private Instant createdAt;
}
