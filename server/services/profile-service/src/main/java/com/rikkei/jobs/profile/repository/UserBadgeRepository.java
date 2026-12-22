package com.rikkei.jobs.profile.repository;

import com.rikkei.jobs.profile.entity.UserBadge;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserBadgeRepository extends JpaRepository<UserBadge, UUID> {

    List<UserBadge> findAllByUserId(UUID userId);

    List<UserBadge> findAllByUserIdAndRevokedAtIsNull(UUID userId);
}
