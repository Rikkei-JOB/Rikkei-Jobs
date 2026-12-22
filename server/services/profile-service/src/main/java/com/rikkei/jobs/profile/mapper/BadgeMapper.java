package com.rikkei.jobs.profile.mapper;

import com.rikkei.jobs.profile.dto.BadgeView;
import com.rikkei.jobs.profile.entity.Badge;
import com.rikkei.jobs.profile.entity.UserBadge;
import org.springframework.stereotype.Component;

/** Ghép định nghĩa huy hiệu với bản ghi cấp huy hiệu của người dùng sang {@link BadgeView}. */
@Component
public class BadgeMapper {

    /** Ánh xạ huy hiệu và lần cấp tương ứng sang DTO trả về cho API. */
    public BadgeView toView(Badge badge, UserBadge held, String condition) {
        return new BadgeView(
                badge.getId(),
                badge.getCode(),
                badge.getName(),
                badge.getIcon(),
                condition,
                held.getGrantedAt(),
                held.getRevokedAt());
    }
}
