package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.Enrollment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy vấn ghi danh khoá học LMS của ứng viên. */
public interface EnrollmentRepository extends JpaRepository<Enrollment, UUID> {

    /** Danh sách ghi danh của ứng viên, sắp theo thời điểm ghi danh mới nhất trước. */
    List<Enrollment> findByUserIdOrderByEnrolledAtDesc(UUID userId);

    /** Tìm ghi danh theo cặp người dùng và mã khoá học LMS. */
    Optional<Enrollment> findByUserIdAndLmsCourseId(UUID userId, String lmsCourseId);

    /** Kiểm tra ứng viên đã ghi danh khoá học LMS chỉ định hay chưa. */
    boolean existsByUserIdAndLmsCourseId(UUID userId, String lmsCourseId);

    /**
     * Lấy các ghi danh còn mở của một ứng viên: chưa COMPLETED,
     * hoặc đã COMPLETED nhưng chưa đồng bộ bằng chứng sang profile-service.
     */
    @Query(
            "select e from Enrollment e "
                    + "where e.userId = :userId "
                    + "and (e.status <> com.rikkei.jobs.learning.entity.EnrollmentStatus.COMPLETED "
                    + "or e.evidenceSyncedAt is null)")
    List<Enrollment> findOpenByUserId(@Param("userId") UUID userId);

    /**
     * Lấy danh sách userId (không trùng) đang có ít nhất một ghi danh còn mở
     * để job định kỳ đồng bộ tiến độ và ghi bù bằng chứng.
     */
    @Query(
            "select distinct e.userId from Enrollment e "
                    + "where e.status <> com.rikkei.jobs.learning.entity.EnrollmentStatus.COMPLETED "
                    + "or e.evidenceSyncedAt is null")
    List<UUID> findUserIdsWithOpenEnrollments();
}
