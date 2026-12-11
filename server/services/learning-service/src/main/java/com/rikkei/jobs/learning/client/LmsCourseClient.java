package com.rikkei.jobs.learning.client;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.exception.LearningException;
import java.util.List;

/**
 * Client giao tiếp với hệ thống LMS để lấy danh sách khoá học, ghi danh và tra cứu tiến độ học tập.
 * Không thử lại khi gặp lỗi; tự động đính kèm {@code X-Service-Key} từ cấu hình.
 */
public interface LmsCourseClient {

    /**
     * Lấy toàn bộ danh sách khoá học từ LMS ({@code GET /lms/courses}).
     *
     * @return danh sách khoá học (có thể rỗng)
     * @throws LearningException với mã {@code EXTERNAL_UNAVAILABLE} khi thiếu cấu hình, lỗi kết nối/timeout,
     *         LMS trả mã HTTP không thành công hoặc dữ liệu phản hồi sai định dạng
     */
    List<LmsCourse> courses();

    /**
     * Ghi danh học viên vào một khoá học trên LMS ({@code POST /lms/enrollments}).
     *
     * @param lmsUserId mã người dùng trên LMS
     * @param courseId mã khoá học trên LMS
     * @return bản ghi ghi danh vừa tạo
     * @throws LearningException với mã {@code ALREADY_ENROLLED} khi LMS trả HTTP 409;
     *         hoặc với mã {@code EXTERNAL_UNAVAILABLE} khi thiếu cấu hình, tham số không hợp lệ,
     *         lỗi mạng/timeout, mã HTTP khác 201/404/409 hoặc dữ liệu phản hồi sai định dạng/không khớp yêu cầu
     * @throws ResourceNotFoundException khi LMS trả HTTP 404 (không tìm thấy khoá học hoặc tài khoản LMS)
     */
    LmsEnrollment enroll(String lmsUserId, String courseId);

    /**
     * Lấy danh sách các lượt ghi danh của một học viên trên LMS ({@code GET /lms/enrollments/{lmsUserId}}).
     *
     * @param lmsUserId mã người dùng trên LMS
     * @return danh sách ghi danh của học viên (có thể rỗng)
     * @throws LearningException với mã {@code EXTERNAL_UNAVAILABLE} khi thiếu cấu hình, tham số không hợp lệ,
     *         lỗi kết nối/timeout, LMS trả mã HTTP lỗi (kể cả 404) hoặc dữ liệu phản hồi sai định dạng/không khớp {@code lmsUserId}
     */
    List<LmsEnrollment> enrollments(String lmsUserId);
}
