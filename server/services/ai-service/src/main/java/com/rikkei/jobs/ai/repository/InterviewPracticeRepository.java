package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.InterviewPractice;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InterviewPracticeRepository extends JpaRepository<InterviewPractice, UUID> {

    Optional<InterviewPractice> findByIdAndUserId(UUID id, UUID userId);

    Optional<InterviewPractice> findFirstByUserIdAndJobIdAndStatus(UUID userId, UUID jobId, InterviewPractice.Status status);

    List<InterviewPractice> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
