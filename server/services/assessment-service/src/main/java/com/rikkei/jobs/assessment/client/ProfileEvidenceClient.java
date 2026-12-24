package com.rikkei.jobs.assessment.client;

import java.util.List;
import java.util.UUID;

/** Gọi profile-service ghi bằng chứng kỹ năng của mentor (idempotent theo evaluationRef). */
public interface ProfileEvidenceClient {

    /**
     * Thay toàn bộ nhóm bằng chứng của evaluationRef; records rỗng để xoá nhóm (bù trừ).
     *
     * @throws com.rikkei.jobs.assessment.config.ExternalUnavailableException khi profile-service lỗi hoặc không phản hồi
     */
    void pushMentorEvidence(UUID userId, String evaluationRef, List<MentorSkillRecord> records, String bearerToken);

    void pushScopedMentorEvidence(UUID userId, String evaluationRef, List<MentorSkillRecord> records);
}
