package com.rikkei.jobs.recruitment.repository;

import com.rikkei.jobs.recruitment.entity.Offer;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OfferRepository extends JpaRepository<Offer, UUID> {
    @Query("select o from Offer o where o.applicationId = :applicationId and o.version = (select max(v.version) from Offer v where v.applicationId = :applicationId)")
    Optional<Offer> findByApplicationId(@Param("applicationId") UUID applicationId);

    java.util.List<Offer> findByApplicationIdOrderByVersionDesc(UUID applicationId);
    Optional<Offer> findBySentHistoryId(UUID sentHistoryId);

    @Query("select o from Offer o join Application a on a.id = o.applicationId where a.userId = :userId")
    Page<Offer> findByOwner(@Param("userId") UUID userId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Offer o where o.applicationId = :applicationId and o.version = (select max(v.version) from Offer v where v.applicationId = :applicationId)")
    Optional<Offer> findByApplicationIdForUpdate(@Param("applicationId") UUID applicationId);
}
