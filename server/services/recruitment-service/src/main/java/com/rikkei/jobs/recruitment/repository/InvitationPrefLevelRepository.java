package com.rikkei.jobs.recruitment.repository;

import com.rikkei.jobs.recruitment.entity.InvitationPrefLevel;
import com.rikkei.jobs.recruitment.entity.InvitationPrefLevelId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvitationPrefLevelRepository extends JpaRepository<InvitationPrefLevel, InvitationPrefLevelId> {
    List<InvitationPrefLevel> findByUserIdIn(List<UUID> users);
    List<InvitationPrefLevel> findByUserId(UUID userId);
    void deleteByUserId(UUID userId);
}
