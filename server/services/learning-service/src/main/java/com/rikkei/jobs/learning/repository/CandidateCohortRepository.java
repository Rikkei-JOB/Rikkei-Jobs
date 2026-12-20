package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.CandidateCohort;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Truy vấn bản sao cohort (tên, lớp, khoá) của ứng viên. */
public interface CandidateCohortRepository extends JpaRepository<CandidateCohort, UUID> {

    /** Cập nhật bản sao của một ứng viên; trả số dòng đổi (0 nếu chưa có dòng). */
    @Modifying
    @Transactional
    @Query(
            "update CandidateCohort c set c.fullName = :fullName, c.classCode = :classCode, "
                    + "c.courseName = :courseName, c.syncedAt = :syncedAt where c.userId = :userId")
    int updateCohort(
            @Param("userId") UUID userId,
            @Param("fullName") String fullName,
            @Param("classCode") String classCode,
            @Param("courseName") String courseName,
            @Param("syncedAt") Instant syncedAt);

    /** Các userId (không trùng) đã có ghi danh nhưng chưa có bản sao cohort, để job bù. */
    @Query(
            "select distinct e.userId from Enrollment e "
                    + "where not exists (select 1 from CandidateCohort c where c.userId = e.userId)")
    List<UUID> findUserIdsWithoutCohort();
}
