package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.learning.client.CourseEvidence;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsEnrollment;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.client.ProfileEvidenceClient;
import com.rikkei.jobs.learning.dto.response.EnrollmentResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.service.EnrollmentRefreshService;
import com.rikkei.jobs.learning.service.EnrollmentService;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import com.rikkei.jobs.learning.util.CourseScore;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Đồng bộ tiến độ khoá học từ LMS và ghi bằng chứng sang profile-service.
 *
 * <p>Cố ý KHÔNG dùng {@code @Transactional}: lời gọi HTTP sang LMS/identity/profile không được giữ
 * một giao dịch DB mở. Mỗi dòng được {@code save} với trạng thái mới TRƯỚC, rồi mới gọi profile-service
 * để ghi bằng chứng; nếu ghi bằng chứng lỗi thì trạng thái hoàn thành vẫn được giữ và
 * {@code evidence_synced_at} để trống, lần đồng bộ sau sẽ thử lại.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EnrollmentRefreshServiceImpl implements EnrollmentRefreshService {

    private final EnrollmentRepository enrollmentRepository;
    private final SkillCourseMappingRepository skillCourseMappingRepository;
    private final LmsIdentityClient lmsIdentityClient;
    private final LmsCourseClient lmsCourseClient;
    private final ProfileEvidenceClient profileEvidenceClient;
    private final EnrollmentService enrollmentService;
    private final LearningPathReconciler learningPathReconciler;

    @Override
    public void sync(UUID userId) {
        List<Enrollment> open = enrollmentRepository.findOpenByUserId(userId);
        if (open.isEmpty()) {
            return;
        }
        // Lỗi identity/LMS cố ý lan ra ngoài; chưa save gì nên không có thay đổi nào.
        String lmsUserId = lmsIdentityClient.lmsUserId(userId);
        Map<String, LmsEnrollment> remoteByCourse = new HashMap<>();
        for (LmsEnrollment remote : lmsCourseClient.enrollments(lmsUserId)) {
            remoteByCourse.putIfAbsent(remote.courseId(), remote);
        }

        for (Enrollment enrollment : open) {
            try {
                syncOne(userId, enrollment, remoteByCourse.get(enrollment.getLmsCourseId()));
            } catch (RuntimeException ex) {
                log.warn("Bỏ qua ghi danh {} do lỗi dữ liệu khi đồng bộ: {}", enrollment.getId(), ex.toString());
            }
        }
        // Một lần sau cả mẻ: cập nhật trạng thái bước lộ trình theo ghi danh vừa đồng bộ.
        notifyLearningPath(userId);
    }

    @Override
    public List<EnrollmentResponse> refresh(UUID userId) {
        sync(userId);
        return enrollmentService.list(userId);
    }

    /** Cập nhật lộ trình học; lỗi chỉ log WARN, không bao giờ làm hỏng luồng đồng bộ ghi danh. */
    private void notifyLearningPath(UUID userId) {
        try {
            learningPathReconciler.reconcile(userId);
        } catch (RuntimeException ex) {
            log.warn("Không cập nhật được lộ trình học của người dùng {} sau khi đồng bộ: {}", userId, ex.toString());
        }
    }

    private void syncOne(UUID userId, Enrollment enrollment, LmsEnrollment remote) {
        if (remote == null) {
            log.info("LMS không trả ghi danh {} (khoá {}), giữ nguyên", enrollment.getId(), enrollment.getLmsCourseId());
            return;
        }
        if (parseStatus(remote.status()).isEmpty()) {
            log.warn("Trạng thái lạ '{}' của ghi danh {}, bỏ qua dòng", remote.status(), enrollment.getId());
            return;
        }
        if (remote.progress() < 0 || remote.progress() > 100) {
            log.warn("Tiến độ {} ngoài 0..100 của ghi danh {}, bỏ qua dòng", remote.progress(), enrollment.getId());
            return;
        }
        // Lưu trạng thái mới trước khi gọi profile-service.
        if (applyRemote(enrollment, remote)) {
            enrollmentRepository.save(enrollment);
        }
        // Chỉ ghi bằng chứng khi điểm LMS của lần sync này hợp lệ (không dựa vào điểm cũ trên dòng).
        if (enrollment.getStatus() == EnrollmentStatus.COMPLETED && enrollment.getEvidenceSyncedAt() == null) {
            if (CourseScore.fromLms(remote.score()).isPresent()) {
                writeEvidence(userId, enrollment);
            } else {
                // COMPLETED nhưng điểm LMS lần này chưa hợp lệ (null hoặc ngoài 0..10). KHÔNG đánh dấu đã đồng bộ:
                // điểm có thể chỉ tạm thiếu (LMS chấm chậm), nếu khoá lại tập "còn mở" thì bằng chứng sẽ mất vĩnh
                // viễn. Giữ dòng trong tập "còn mở" để lần đồng bộ sau (refresh thủ công hoặc job đêm) thử lại;
                // mỗi lần sync chỉ gọi LMS một lần theo mẻ nên không gọi dồn dập.
                log.debug("Ghi danh {} đã COMPLETED nhưng điểm LMS {} chưa hợp lệ: chưa ghi bằng chứng, sẽ thử lại lần sau",
                        enrollment.getId(), remote.score());
            }
        }
    }

    /** Áp dữ liệu LMS lên dòng ghi danh; trả true khi dòng có thay đổi. Đã kiểm tra status/progress hợp lệ. */
    private boolean applyRemote(Enrollment enrollment, LmsEnrollment remote) {
        boolean changed = false;
        EnrollmentStatus remoteStatus = parseStatus(remote.status()).orElseThrow();

        // Dòng đã COMPLETED không bị hạ trạng thái hay tiến độ.
        if (enrollment.getStatus() != EnrollmentStatus.COMPLETED) {
            if (enrollment.getStatus() != remoteStatus) {
                enrollment.setStatus(remoteStatus);
                changed = true;
            }
            if (enrollment.getProgress() != remote.progress()) {
                enrollment.setProgress(remote.progress());
                changed = true;
            }
        }

        Optional<BigDecimal> score = CourseScore.fromLms(remote.score());
        if (score.isPresent()) {
            BigDecimal current = enrollment.getScore();
            if (current == null || current.compareTo(score.get()) != 0) {
                enrollment.setScore(score.get());
                changed = true;
            }
        } else if (remote.score() != null) {
            log.warn("Điểm {} của ghi danh {} ngoài khoảng 0..10, không ghi đè điểm hiện có",
                    remote.score(), enrollment.getId());
        }

        if (enrollment.getStatus() == EnrollmentStatus.COMPLETED && enrollment.getCompletedAt() == null) {
            enrollment.setCompletedAt(Instant.now());
            changed = true;
        }
        return changed;
    }

    /** Ghi bằng chứng sang profile-service; lỗi chỉ log WARN, để evidence_synced_at trống cho lần sau. */
    private void writeEvidence(UUID userId, Enrollment enrollment) {
        String name = skillCourseMappingRepository
                .findByLmsCourseIdAndSkillId(enrollment.getLmsCourseId(), enrollment.getSkillId())
                .map(m -> m.getCourseName())
                .orElse(enrollment.getLmsCourseId());
        Instant recordedAt = enrollment.getCompletedAt() != null ? enrollment.getCompletedAt() : Instant.now();
        CourseEvidence evidence = new CourseEvidence("DT02:" + enrollment.getId(), enrollment.getSkillId(),
                "Khoá LMS: " + name, enrollment.getScore(), recordedAt);
        try {
            profileEvidenceClient.write(userId, evidence);
        } catch (LearningException ex) {
            log.warn("Ghi bằng chứng cho ghi danh {} thất bại, sẽ thử lại lần sau: {}",
                    enrollment.getId(), ex.getMessage());
            return;
        }
        enrollment.setEvidenceSyncedAt(Instant.now());
        enrollmentRepository.save(enrollment);
    }

    private static Optional<EnrollmentStatus> parseStatus(String status) {
        if (status == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(EnrollmentStatus.valueOf(status));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
