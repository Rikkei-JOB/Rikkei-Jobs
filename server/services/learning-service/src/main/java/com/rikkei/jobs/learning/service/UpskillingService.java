package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingRowResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingSummaryResponse;

/** Màn đào tạo bổ sung của nhân viên: danh sách theo ứng viên và phần tổng hợp. */
public interface UpskillingService {

    /**
     * Một trang ứng viên theo bộ lọc. {@code page} từ 1, {@code size} 1..100; tham số sai ném
     * {@code BadRequestException}.
     */
    PageResponse<UpskillingRowResponse> list(
            String courseName, String classCode, String status, String skillId, int page, int size);

    /** Số đang học, số đã hoàn thành và tối đa 5 kỹ năng bị thiếu nhiều nhất. */
    UpskillingSummaryResponse summary();
}
