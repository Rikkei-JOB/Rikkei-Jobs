package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.dto.response.TargetPositionResponse;
import java.util.List;

/** Dịch vụ truy vấn danh sách vị trí mục tiêu mẫu. */
public interface TargetPositionService {

    /** Lấy tất cả vị trí mục tiêu mẫu theo thứ tự {@code id} tăng dần kèm số lượng kỹ năng yêu cầu. */
    List<TargetPositionResponse> positions();
}
