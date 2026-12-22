package com.rikkei.jobs.recruitment.repository;

import com.rikkei.jobs.recruitment.entity.InvitationBlock;
import com.rikkei.jobs.recruitment.entity.InvitationBlockId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvitationBlockRepository extends JpaRepository<InvitationBlock, InvitationBlockId> {
    List<InvitationBlock> findByCompanyIdAndUserIdIn(UUID companyId, List<UUID> users);
    boolean existsByUserIdAndCompanyId(UUID userId, UUID companyId);
    List<InvitationBlock> findByUserIdOrderByCreatedAtDesc(UUID userId);
    void deleteByUserIdAndCompanyId(UUID userId, UUID companyId);
}
