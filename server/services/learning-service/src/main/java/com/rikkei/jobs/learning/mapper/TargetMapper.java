package com.rikkei.jobs.learning.mapper;

import com.rikkei.jobs.learning.dto.response.TargetPositionResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.TargetPosition;
import com.rikkei.jobs.learning.entity.TargetType;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Chuyển đổi vị trí mục tiêu và thông tin JD sang DTO trả về cho API mục tiêu. */
@Component
public class TargetMapper {

    /** Ánh xạ vị trí mục tiêu mẫu kèm số lượng kỹ năng sang {@link TargetPositionResponse}. */
    public TargetPositionResponse toResponse(TargetPosition position, int skillCount) {
        return new TargetPositionResponse(
                position.getId(),
                position.getCode(),
                position.getName(),
                position.getDescription(),
                skillCount);
    }

    /** Ánh xạ vị trí mục tiêu mẫu sang {@link TargetResponse} với loại {@link TargetType#POSITION}. */
    public TargetResponse toTarget(TargetPosition position) {
        return new TargetResponse(TargetType.POSITION, position.getId(), position.getName());
    }

    /** Tạo {@link TargetResponse} cho mục tiêu là JD; giữ {@code null} nếu tiêu đề không có. */
    public TargetResponse toJobTarget(UUID jobId, String title) {
        return new TargetResponse(TargetType.JOB, jobId, title);
    }
}
