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
    interface UserSummary {
        UUID getUserId();
        long getPending();
        java.time.Instant getLastInvite();
    }

    @Query("""
        select i.userId as userId,
               sum(case when i.jobDeadline is null or i.jobDeadline >= :today then 1 else 0 end) as pending,
               max(case when i.companyId = :company then i.createdAt else null end) as lastInvite
        from JobInvitation i
        where i.status = :status and i.userId in :users
        group by i.userId
        """)
    List<UserSummary> summarize(@Param("users") Collection<UUID> users, @Param("company") UUID company,
                                @Param("status") InvitationStatus status, @Param("today") java.time.LocalDate today);

    long countByJobIdAndStatus(UUID jobId, InvitationStatus status);

    /** Trần "hộp lời mời" của ứng viên. */
    long countByUserIdAndStatus(UUID userId, InvitationStatus status);

    /**
     * Trần hộp lời mời chỉ tính lời mời còn sống: lời mời đã quá hạn nộp không được chiếm chỗ vĩnh viễn,
     * nếu không ứng viên lờ 5 lời mời rồi để chúng hết hạn là bị khoá hẳn, không ai mời được nữa.
     */
    @Query("""
        select count(i) from JobInvitation i
        where i.userId = :userId and i.status = :status
          and (i.jobDeadline is null or i.jobDeadline >= :today)
        """)
    long countLivePending(@Param("userId") UUID userId, @Param("status") InvitationStatus status,
                          @Param("today") java.time.LocalDate today);

    /** Khoảng nguội chỉ áp cho lời mời CHƯA được trả lời; người vừa ứng tuyển không bị coi là khó gần. */
    Optional<JobInvitation> findFirstByCompanyIdAndUserIdAndStatusOrderByCreatedAtDesc(
        UUID companyId, UUID userId, InvitationStatus status);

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
