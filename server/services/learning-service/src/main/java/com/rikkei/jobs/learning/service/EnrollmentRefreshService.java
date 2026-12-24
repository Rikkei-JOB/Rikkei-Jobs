package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.dto.response.EnrollmentResponse;
import java.util.List;
import java.util.UUID;

/** Đồng bộ tiến độ khoá học từ LMS và ghi bằng chứng khoá hoàn thành sang profile-service. */
public interface EnrollmentRefreshService {

    /**
     * Đồng bộ các ghi danh còn mở của một ứng viên với LMS rồi ghi bằng chứng cho khoá đã hoàn thành.
     * Lỗi của identity-service hoặc LMS được ném ra ngoài; lỗi ghi bằng chứng không ném.
     *
     * @param userId id ứng viên
     */
    void sync(UUID userId);

    /**
     * Gọi {@link #sync(UUID)} rồi trả danh sách ghi danh mới nhất của ứng viên.
     *
     * @param userId id ứng viên
     * @return các ghi danh, mới nhất trước
     */
    List<EnrollmentResponse> refresh(UUID userId);
}
