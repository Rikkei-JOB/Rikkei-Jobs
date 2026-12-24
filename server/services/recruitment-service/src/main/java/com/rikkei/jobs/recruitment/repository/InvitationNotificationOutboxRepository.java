package com.rikkei.jobs.recruitment.repository;

import com.rikkei.jobs.recruitment.entity.InvitationNotificationOutbox;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvitationNotificationOutboxRepository
    extends JpaRepository<InvitationNotificationOutbox, UUID> {
    Optional<InvitationNotificationOutbox> findByInvitationId(UUID invitationId);
}
