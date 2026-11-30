package com.rikkei.jobs.recruitment.repository;

import com.rikkei.jobs.recruitment.entity.InvitationPrefs;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvitationPrefsRepository extends JpaRepository<InvitationPrefs, UUID> {
    Optional<InvitationPrefs> findByUserId(UUID userId);
}
