package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.profile.dto.BadgeView;
import com.rikkei.jobs.profile.dto.SkillProfileView;
import com.rikkei.jobs.profile.repository.CandidateProfileRepository;
import com.rikkei.jobs.profile.service.badge.BadgeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class SkillProfileAccessService {
    private final CandidateProfileRepository profiles;
    private final SkillProfileService core;
    private final BadgeService badgeService;

    /**
     * Kiểm tra quyền xem hồ sơ năng lực: chỉ chủ hồ sơ hoặc hồ sơ đã công khai mới được xem,
     * các trường hợp còn lại trả 404. Giao dịch ngắn kết thúc ngay khi phương thức trả về.
     */
    public void requireVisible(UUID ownerId, UUID viewerId) {
        if (viewerId == null || ownerId == null || (!ownerId.equals(viewerId)
                && !profiles.isPublic(ownerId))) {
            throw new ResourceNotFoundException("Không tìm thấy hồ sơ năng lực");
        }
    }

    /**
     * Lý do chỉnh tay chỉ hiện với chủ hồ sơ hoặc admin; người xem công khai khác nhận {@code reason=null}.
     */
    public List<SkillProfileView> getSkills(UUID ownerId, UUID viewerId, Role viewerRole) {
        requireVisible(ownerId, viewerId);
        boolean includeManualReason = ownerId.equals(viewerId) || viewerRole == Role.ADMIN;
        return core.getSkills(ownerId, includeManualReason);
    }

    public List<BadgeView> getBadges(UUID ownerId, UUID viewerId, boolean includeRevoked) {
        requireVisible(ownerId, viewerId);
        return badgeService.list(ownerId, includeRevoked && ownerId.equals(viewerId));
    }
}
