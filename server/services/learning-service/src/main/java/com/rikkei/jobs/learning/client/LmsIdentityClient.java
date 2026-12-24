package com.rikkei.jobs.learning.client;

import java.util.UUID;

/** Lấy mã người dùng bên LMS của một ứng viên từ identity-service. */
public interface LmsIdentityClient {

    /**
     * Trả về {@code lmsUserId} của ứng viên.
     *
     * @param userId id người dùng (lấy từ JWT)
     * @return mã người dùng bên LMS, không rỗng
     * @throws com.rikkei.jobs.common.config.exception.ResourceNotFoundException khi tài khoản chưa liên kết LMS
     * @throws com.rikkei.jobs.learning.exception.LearningException {@code EXTERNAL_UNAVAILABLE} khi identity-service lỗi
     */
    String lmsUserId(UUID userId);
}
