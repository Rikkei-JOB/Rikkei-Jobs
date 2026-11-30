package com.rikkei.jobs.company.repository;

import com.rikkei.jobs.company.entity.Shortlist;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface ShortlistRepository extends JpaRepository<Shortlist, UUID> {
    Page<Shortlist> findByJobId(UUID jobId, Pageable pageable);
    boolean existsByJobIdAndUserId(UUID jobId, UUID userId);
    @Transactional void deleteByJobIdAndUserId(UUID jobId, UUID userId);
    @Query("select s.userId from Shortlist s where s.jobId = ?1 and s.userId in ?2")
    List<UUID> findShortlistedUserIds(UUID jobId, Collection<UUID> userIds);
}
