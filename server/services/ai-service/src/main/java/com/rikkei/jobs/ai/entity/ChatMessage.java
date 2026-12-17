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

/** AI-04: một tin của hội thoại CAREER, thứ tự theo id. tokens chỉ có ở tin của trợ lý, null nếu bị dừng giữa chừng. */
@Entity
@Table(name = "chat_messages")
@Getter
@NoArgsConstructor
public class ChatMessage {

    public enum Role { USER, ASSISTANT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id")
    private UUID conversationId;

    @Enumerated(EnumType.STRING)
    private Role role;

    private String content;

    private Integer tokens;

    @Column(name = "created_at")
    private Instant createdAt;

    public ChatMessage(UUID conversationId, Role role, String content, Integer tokens, Instant createdAt) {
        this.conversationId = conversationId;
        this.role = role;
        this.content = content;
        this.tokens = tokens;
        this.createdAt = createdAt;
    }
}
