package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.ChatConversation;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatConversationRepository extends JpaRepository<ChatConversation, UUID> {

    Optional<ChatConversation> findByIdAndUserId(UUID id, UUID userId);

    Optional<ChatConversation> findByPracticeId(UUID practiceId);

    List<ChatConversation> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
