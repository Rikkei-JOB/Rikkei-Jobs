package com.rikkei.jobs.profile.mapper;

import com.rikkei.jobs.profile.dto.ManualScoreView;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.ScoreAdjustmentView;
import com.rikkei.jobs.profile.entity.admin.ScoreAdjustment;
import org.springframework.stereotype.Component;

/** Chuyển đổi bản ghi điểm chỉnh tay sang DTO trả về cho admin và hồ sơ kỹ năng. */
@Component
public class ScoreAdjustmentMapper {

    /** Ánh xạ bản ghi chỉnh điểm sang DTO quản trị đầy đủ. */
    public ScoreAdjustmentView toView(ScoreAdjustment entity) {
        return new ScoreAdjustmentView(
                entity.getId(),
                entity.getUserId(),
                entity.getSkillId(),
                entity.getOldScore(),
                entity.getNewScore(),
                entity.getReason(),
                entity.getAdminId(),
                entity.getCreatedAt(),
                entity.getRemovedAt());
    }

    /** Ánh xạ bản ghi đang hiệu lực sang DTO hiển thị trên hồ sơ; trả {@code null} nếu không có. */
    public ManualScoreView toManual(ScoreAdjustment entity) {
        if (entity == null) {
            return null;
        }
        return new ManualScoreView(entity.getNewScore(), entity.getReason(), entity.getCreatedAt());
    }
}
