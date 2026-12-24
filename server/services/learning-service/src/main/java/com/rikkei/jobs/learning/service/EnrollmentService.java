package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.dto.request.EnrollRequest;
import com.rikkei.jobs.learning.dto.response.EnrollmentResponse;
import java.util.List;
import java.util.UUID;

/** Ghi danh khoá học LMS đã được gợi ý và xem danh sách khoá đã ghi danh của chính người gọi. */
public interface EnrollmentService {

    /**
     * Ghi danh người gọi vào khoá học LMS cho một kỹ năng.
     *
     * @param userId  id người gọi
     * @param request khoá học LMS và kỹ năng; phải khớp một ánh xạ kỹ năng-khoá học
     * @return bản ghi ghi danh vừa tạo
     */
    EnrollmentResponse enroll(UUID userId, EnrollRequest request);

    /**
     * Danh sách khoá đã ghi danh của người gọi, mới nhất trước. Không lỗi khi LMS không khả dụng.
     *
     * @param userId id người gọi
     * @return các ghi danh theo thứ tự thời gian ghi danh giảm dần
     */
    List<EnrollmentResponse> list(UUID userId);
}
