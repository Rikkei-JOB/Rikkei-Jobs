package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.AiDraft;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiDraftRepository extends JpaRepository<AiDraft, UUID> {

    Optional<AiDraft> findByIdAndUserId(UUID id, UUID userId);

    List<AiDraft> findByCvIdAndUserIdOrderByCreatedAtDesc(UUID cvId, UUID userId);
}
