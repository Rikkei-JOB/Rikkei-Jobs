package com.rikkei.jobs.recruitment.repository;
import com.rikkei.jobs.recruitment.entity.InternshipPlacement;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface InternshipPlacementRepository extends JpaRepository<InternshipPlacement,UUID>,JpaSpecificationExecutor<InternshipPlacement> {
    boolean existsByUserIdAndStatus(UUID userId,String status);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from InternshipPlacement p where p.id=:id")
    Optional<InternshipPlacement> findForUpdate(@Param("id") UUID id);
}
