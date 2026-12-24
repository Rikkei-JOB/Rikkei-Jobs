package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.ChatMessage;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findByConversationIdOrderById(UUID conversationId);

    /** 10 tin gần nhất, mới nhất trước. */
    List<ChatMessage> findTop10ByConversationIdOrderByIdDesc(UUID conversationId);
}
