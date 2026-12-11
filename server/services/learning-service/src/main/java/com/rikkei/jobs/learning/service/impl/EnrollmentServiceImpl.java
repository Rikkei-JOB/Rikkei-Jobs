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
import com.rikkei.jobs.learning.service.EnrollmentService;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Triển khai ghi danh khoá học. Cố ý KHÔNG dùng {@code @Transactional}: có gọi HTTP sang LMS và
 * identity, không giữ kết nối DB trong lúc chờ dịch vụ ngoài.
 */
@Service
@RequiredArgsConstructor
public class EnrollmentServiceImpl implements EnrollmentService {

    private final SkillCourseMappingRepository mappingRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final LmsIdentityClient lmsIdentityClient;
    private final LmsCourseClient lmsCourseClient;
    private final EnrollmentMapper mapper;

    @Override
    public EnrollmentResponse enroll(UUID userId, EnrollRequest request) {
        SkillCourseMapping mapping = mappingRepository
                .findByLmsCourseIdAndSkillId(request.lmsCourseId(), request.skillId())
                .orElseThrow(() -> new ResourceNotFoundException("Khoá học không phù hợp với kỹ năng đã chọn"));

        // Chặn trùng trước khi gọi identity hay LMS.
        if (enrollmentRepository.existsByUserIdAndLmsCourseId(userId, request.lmsCourseId())) {
            throw new LearningException(LearningErrorCode.ALREADY_ENROLLED);
        }

        String lmsUserId = lmsIdentityClient.lmsUserId(userId);
        LmsEnrollment lms = lmsCourseClient.enroll(lmsUserId, request.lmsCourseId());

        // Chỉ lưu khi LMS đã ghi danh thành công.
        Enrollment enrollment = new Enrollment();
        enrollment.setUserId(userId);
        enrollment.setLmsCourseId(request.lmsCourseId());
        enrollment.setSkillId(request.skillId());
        enrollment.setStatus(EnrollmentStatus.ENROLLED);
        enrollment.setProgress(0);
        enrollment.setScore(null);
        enrollment.setEnrolledAt(lms.enrolledAt() != null ? lms.enrolledAt() : Instant.now());

        Enrollment saved;
        try {
            saved = enrollmentRepository.save(enrollment);
        } catch (DataIntegrityViolationException e) {
            // Hai request đồng thời cùng khoá: ràng buộc duy nhất của DB chặn bản thứ hai.
            throw new LearningException(LearningErrorCode.ALREADY_ENROLLED);
        }
        return mapper.toResponse(saved, mapping.getCourseName());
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
}
