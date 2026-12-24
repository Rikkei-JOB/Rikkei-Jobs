package com.rikkei.jobs.assessment.repository;

import com.rikkei.jobs.assessment.entity.SelfAssessmentLock;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SelfAssessmentLockRepository extends JpaRepository<SelfAssessmentLock, UUID> {

    /** SELECT ... FOR UPDATE: hai lần nộp đồng thời của cùng người dùng chạy lần lượt. Chỉ gọi trong transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from SelfAssessmentLock l where l.userId = :userId")
    Optional<SelfAssessmentLock> findForUpdateByUserId(@Param("userId") UUID userId);
}
