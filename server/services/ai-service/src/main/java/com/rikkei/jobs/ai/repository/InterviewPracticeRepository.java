package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.InterviewPractice;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InterviewPracticeRepository extends JpaRepository<InterviewPractice, UUID> {

    Optional<InterviewPractice> findByIdAndUserId(UUID id, UUID userId);

    Optional<InterviewPractice> findFirstByUserIdAndJobIdAndStatus(UUID userId, UUID jobId, InterviewPractice.Status status);

    List<InterviewPractice> findByUserIdOrderByCreatedAtDesc(UUID userId);

    /** Tính lại giờ bắt đầu khi luyện lại. Trả 0 nếu phiên vừa kết thúc. */
    @Modifying
    @Query("update InterviewPractice p set p.createdAt = :now where p.id = :id "
            + "and p.status = com.rikkei.jobs.ai.entity.InterviewPractice.Status.IN_PROGRESS")
    int restart(@Param("id") UUID id, @Param("now") Instant now);
}
