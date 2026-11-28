package com.rikkei.jobs.recruitment.repository;

import com.rikkei.jobs.recruitment.entity.InvitationStatus;
import com.rikkei.jobs.recruitment.entity.JobInvitation;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobInvitationRepository extends JpaRepository<JobInvitation, UUID> {

    /** Hạn mức mỗi JD đếm theo lời mời đang chờ; lời mời bị từ chối không chiếm chỗ. */
    long countByJobIdAndStatus(UUID jobId, InvitationStatus status);

    /** Trần "hộp lời mời" của ứng viên. */
    long countByUserIdAndStatus(UUID userId, InvitationStatus status);

    Optional<JobInvitation> findByJobIdAndUserId(UUID jobId, UUID userId);

    Optional<JobInvitation> findFirstByCompanyIdAndUserIdOrderByCreatedAtDesc(UUID companyId, UUID userId);

    List<JobInvitation> findByJobIdInAndStatus(Collection<UUID> jobIds, InvitationStatus status);

    Page<JobInvitation> findByUserId(UUID userId, Pageable pageable);

    Page<JobInvitation> findByUserIdAndStatus(UUID userId, InvitationStatus status, Pageable pageable);

    List<JobInvitation> findByUserIdAndCompanyIdIn(UUID userId, Collection<UUID> companyIds);

    @Query("select i.userId from JobInvitation i where i.jobId = :jobId and i.userId in :userIds")
    List<UUID> findInvitedUserIds(@Param("jobId") UUID jobId, @Param("userIds") Collection<UUID> userIds);

    /**
     * Pre-flight Ruling 2: thống kê đơn theo JD cần cả số lời mời đã gửi lẫn số đã thành đơn.
     * Một truy vấn thay vì hai vòng lặp đếm.
     */
    @Query("""
        select i.jobId as jobId, count(i) as total,
               sum(case when i.status = :applied then 1 else 0 end) as appliedCount
        from JobInvitation i where i.jobId in :jobIds group by i.jobId
        """)
    List<JobInviteCounts> countByJobIds(@Param("jobIds") Collection<UUID> jobIds,
                                        @Param("applied") InvitationStatus applied);

    interface JobInviteCounts {
        UUID getJobId();
        long getTotal();
        long getAppliedCount();
    }
}
