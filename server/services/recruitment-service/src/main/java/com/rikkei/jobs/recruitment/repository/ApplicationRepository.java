package com.rikkei.jobs.recruitment.repository;

import com.rikkei.jobs.recruitment.entity.*;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface ApplicationRepository extends JpaRepository<Application, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Application a where a.userId=:userId order by a.id")
    List<Application> findAllForUserUpdate(@Param("userId") UUID userId);

    boolean existsByCompanyIdAndUserId(UUID companyId, UUID userId);
    Page<Application> findByUserId(UUID userId, Pageable page);
    Page<Application> findByUserIdAndStatus(UUID userId, ApplicationStatus status, Pageable page);
    boolean existsByUserIdAndJobIdAndStatusNotIn(UUID userId, UUID jobId, Collection<ApplicationStatus> statuses);
    boolean existsByJobIdAndUserId(UUID jobId, UUID userId);

    /** DN-03: ai trong nhóm này đã nộp đơn cho JD — hỏi một lần cho cả trang thay vì một lần mỗi ứng viên. */
    @org.springframework.data.jpa.repository.Query(
        "select a.userId from Application a where a.jobId = :jobId and a.userId in :userIds")
    java.util.List<UUID> findApplicantUserIds(
        @org.springframework.data.repository.query.Param("jobId") UUID jobId,
        @org.springframework.data.repository.query.Param("userIds") java.util.Collection<UUID> userIds);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Application a where a.id = :id")
    Optional<Application> findForUpdate(@Param("id") UUID id);

    String VISIBLE_APPLICATIONS = """
        from Application a
        where (:companyId is null or a.companyId = :companyId)
          and (:jobId is null or a.jobId = :jobId)
          and (:status is null or a.status = :status)
          and (:onboardConfirmed is null
            or (:onboardConfirmed = true and exists (
                select e.id from EmploymentRecord e where e.applicationId = a.id and e.confirmedAt is not null))
            or (:onboardConfirmed = false and not exists (
                select e.id from EmploymentRecord e where e.applicationId = a.id and e.confirmedAt is not null)))
        """;

    @Query("select a " + VISIBLE_APPLICATIONS)
    Page<Application> findVisible(@Param("companyId") UUID companyId, @Param("jobId") UUID jobId,
        @Param("status") ApplicationStatus status, @Param("onboardConfirmed") Boolean onboardConfirmed, Pageable page);

    interface ApplicantRef {
        UUID getId();
        UUID getUserId();
    }

    @Query("select a.id as id, a.userId as userId " + VISIBLE_APPLICATIONS)
    List<ApplicantRef> findVisibleApplicantRefs(@Param("companyId") UUID companyId, @Param("jobId") UUID jobId,
        @Param("status") ApplicationStatus status, @Param("onboardConfirmed") Boolean onboardConfirmed, Sort sort);
}
