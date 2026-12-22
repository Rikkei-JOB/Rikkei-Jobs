package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsEnrollment;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.dto.request.EnrollRequest;
import com.rikkei.jobs.learning.dto.response.EnrollmentResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.mapper.EnrollmentMapper;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.service.CohortSyncService;
import com.rikkei.jobs.learning.service.EnrollmentService;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import com.rikkei.jobs.learning.util.CourseScore;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Triển khai ghi danh khoá học. Cố ý KHÔNG dùng {@code @Transactional}: có gọi HTTP sang LMS và
 * identity, không giữ kết nối DB trong lúc chờ dịch vụ ngoài.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EnrollmentServiceImpl implements EnrollmentService {

    private final SkillCourseMappingRepository mappingRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final LmsIdentityClient lmsIdentityClient;
    private final LmsCourseClient lmsCourseClient;
    private final EnrollmentMapper mapper;
    private final LearningPathReconciler learningPathReconciler;
    private final CohortSyncService cohortSyncService;

    @Override
    public EnrollmentResponse enroll(UUID userId, EnrollRequest request) {
        EnrollmentResponse response = doEnroll(userId, request);
        // Chỉ chạy khi ghi danh thành công (kể cả hồi phục từ LMS 409); ngoại lệ đã thoát ra ở trên.
        notifyLearningPath(userId);
        notifyCohort(userId);
        return response;
    }

    /** Cập nhật lộ trình học; lỗi chỉ log WARN, không bao giờ làm hỏng luồng ghi danh. */
    private void notifyLearningPath(UUID userId) {
        try {
            learningPathReconciler.reconcile(userId);
        } catch (RuntimeException ex) {
            log.warn("Không cập nhật được lộ trình học của người dùng {} sau khi ghi danh: {}", userId, ex.toString());
        }
    }

    /** Đồng bộ bản sao cohort; lỗi chỉ log WARN, không bao giờ làm hỏng luồng ghi danh. */
    private void notifyCohort(UUID userId) {
        try {
            cohortSyncService.sync(userId);
        } catch (RuntimeException ex) {
            log.warn("Không đồng bộ được cohort của người dùng {} sau khi ghi danh: {}", userId, ex.toString());
        }
    }

    private EnrollmentResponse doEnroll(UUID userId, EnrollRequest request) {
        SkillCourseMapping mapping = mappingRepository
                .findByLmsCourseIdAndSkillId(request.lmsCourseId(), request.skillId())
                .orElseThrow(() -> new ResourceNotFoundException("Khoá học không phù hợp với kỹ năng đã chọn"));

        // Chặn trùng trước khi gọi identity hay LMS.
        if (enrollmentRepository.existsByUserIdAndLmsCourseId(userId, request.lmsCourseId())) {
            throw new LearningException(LearningErrorCode.ALREADY_ENROLLED);
        }

        String lmsUserId = lmsIdentityClient.lmsUserId(userId);
        LmsEnrollment lms;
        try {
            lms = lmsCourseClient.enroll(lmsUserId, request.lmsCourseId());
        } catch (LearningException e) {
            // LMS báo đã ghi danh (409) nhưng bảng của ta chưa có dòng (lệch dữ liệu): tự hồi phục bằng
            // cách lấy lại ghi danh từ LMS và tạo dòng local, thay vì để người dùng kẹt 409 mãi.
            if (e.getCode() == LearningErrorCode.ALREADY_ENROLLED) {
                return reconcileFromLms(userId, lmsUserId, request, mapping);
            }
            throw e;
        }

        // Chỉ lưu khi LMS đã ghi danh thành công.
        Enrollment enrollment = new Enrollment();
        enrollment.setUserId(userId);
        enrollment.setLmsCourseId(request.lmsCourseId());
        enrollment.setSkillId(request.skillId());
        enrollment.setStatus(EnrollmentStatus.ENROLLED);
        enrollment.setProgress(0);
        enrollment.setScore(null);
        enrollment.setEnrolledAt(lms.enrolledAt() != null ? lms.enrolledAt() : Instant.now());

        try {
            return mapper.toResponse(enrollmentRepository.save(enrollment), mapping.getCourseName());
        } catch (DataIntegrityViolationException e) {
            // Hai request đồng thời cùng khoá: ràng buộc duy nhất của DB chặn bản thứ hai. Trả dòng mà
            // request kia vừa tạo (nhất quán với reconcileFromLms) thay vì 409; chỉ 409 nếu thật sự không có.
            return enrollmentRepository.findByUserIdAndLmsCourseId(userId, request.lmsCourseId())
                    .map(found -> mapper.toResponse(found, mapping.getCourseName()))
                    .orElseThrow(() -> new LearningException(LearningErrorCode.ALREADY_ENROLLED));
        }
    }

    @Override
    public List<EnrollmentResponse> list(UUID userId) {
        List<Enrollment> items = enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId);
        if (items.isEmpty()) {
            return List.of();
        }

        // GET không được lỗi vì LMS lỗi: mất tên từ LMS thì dùng tên dự phòng.
        Map<String, String> namesByCourseId = new HashMap<>();
        try {
            for (LmsCourse course : lmsCourseClient.courses()) {
                namesByCourseId.putIfAbsent(course.courseId(), course.name());
            }
        } catch (LearningException e) {
            // GET không được fail vì LMS lỗi: dùng tên dự phòng và ghi log mức debug để còn lần theo.
            log.debug("Không lấy được tên khoá từ LMS khi liệt kê ghi danh, dùng tên dự phòng: {}", e.getMessage());
            namesByCourseId.clear();
        }

        return items.stream()
                .map(e -> mapper.toResponse(e, courseName(e, namesByCourseId)))
                .toList();
    }

    private String courseName(Enrollment e, Map<String, String> namesByCourseId) {
        String lmsName = namesByCourseId.get(e.getLmsCourseId());
        if (lmsName != null) {
            return lmsName;
        }
        return mappingRepository.findByLmsCourseIdAndSkillId(e.getLmsCourseId(), e.getSkillId())
                .map(SkillCourseMapping::getCourseName)
                .orElse(e.getLmsCourseId());
    }

    /**
     * Tạo lại dòng ghi danh local từ trạng thái trên LMS khi LMS đã có ghi danh mà bảng của ta chưa có
     * (lệch dữ liệu). Nếu LMS không liệt kê khoá đó (mâu thuẫn hiếm) thì giữ nguyên lỗi 409.
     */
    private EnrollmentResponse reconcileFromLms(
            UUID userId, String lmsUserId, EnrollRequest request, SkillCourseMapping mapping) {
        Optional<Enrollment> existing =
                enrollmentRepository.findByUserIdAndLmsCourseId(userId, request.lmsCourseId());
        if (existing.isPresent()) {
            return mapper.toResponse(existing.get(), mapping.getCourseName());
        }
        LmsEnrollment remote = lmsCourseClient.enrollments(lmsUserId).stream()
                .filter(r -> request.lmsCourseId().equals(r.courseId()))
                .findFirst()
                .orElseThrow(() -> new LearningException(LearningErrorCode.ALREADY_ENROLLED));

        Enrollment enrollment = new Enrollment();
        enrollment.setUserId(userId);
        enrollment.setLmsCourseId(request.lmsCourseId());
        enrollment.setSkillId(request.skillId());
        EnrollmentStatus status = parseStatus(remote.status()).orElse(EnrollmentStatus.ENROLLED);
        enrollment.setStatus(status);
        enrollment.setProgress(remote.progress() >= 0 && remote.progress() <= 100 ? remote.progress() : 0);
        enrollment.setScore(CourseScore.fromLms(remote.score()).orElse(null));
        enrollment.setEnrolledAt(remote.enrolledAt() != null ? remote.enrolledAt() : Instant.now());
        if (status == EnrollmentStatus.COMPLETED) {
            // LMS không trả thời điểm hoàn thành nên dùng thời điểm hồi phục: chỉ là mốc xấp xỉ.
            enrollment.setCompletedAt(Instant.now());
        }
        try {
            Enrollment saved = enrollmentRepository.save(enrollment);
            log.info("Hồi phục ghi danh {} từ LMS cho khoá {} (local chưa có khi LMS trả 409)",
                    saved.getId(), request.lmsCourseId());
            return mapper.toResponse(saved, mapping.getCourseName());
        } catch (DataIntegrityViolationException e) {
            // Một request khác vừa tạo dòng: dùng lại dòng đã có thay vì báo lỗi.
            return enrollmentRepository.findByUserIdAndLmsCourseId(userId, request.lmsCourseId())
                    .map(found -> mapper.toResponse(found, mapping.getCourseName()))
                    .orElseThrow(() -> new LearningException(LearningErrorCode.ALREADY_ENROLLED));
        }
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
