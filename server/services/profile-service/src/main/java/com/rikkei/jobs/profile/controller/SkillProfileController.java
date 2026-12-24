package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.profile.dto.BadgeView;
import com.rikkei.jobs.profile.dto.CompositeIndexView;
import com.rikkei.jobs.profile.dto.SkillProfileView;
import com.rikkei.jobs.profile.dto.SelfSkillRequest;
import com.rikkei.jobs.profile.service.CompositeIndexService;
import com.rikkei.jobs.profile.service.SkillProfileAccessService;
import com.rikkei.jobs.profile.service.SkillProfileService;
import com.rikkei.jobs.profile.service.sync.SyncService;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/profiles")
public class SkillProfileController {
    private final SkillProfileAccessService access;
    private final SkillProfileService skills;
    private final SyncService sync;
    private final CompositeIndexService compositeIndex;

    public SkillProfileController(SkillProfileAccessService access,
                                  SkillProfileService skills,
                                  SyncService sync,
                                  CompositeIndexService compositeIndex) {
        this.access = access;
        this.skills = skills;
        this.sync = sync;
        this.compositeIndex = compositeIndex;
    }

    @GetMapping("/me/skills")
    @PreAuthorize(Roles.CANDIDATE)
    public List<SkillProfileView> ownSkills(@AuthenticationPrincipal AuthPrincipal principal) {
        // NT-05: lần đồng bộ cuối quá 1 giờ thì đồng bộ ở luồng nền; trang trả ngay với dữ liệu hiện có.
        sync.syncInBackgroundIfStale(principal.getUserId());
        return access.getSkills(principal.getUserId(), principal.getUserId(), principal.getRole());
    }

    @GetMapping("/{userId}/skills")
    @PreAuthorize("isAuthenticated()")
    public List<SkillProfileView> profileSkills(@PathVariable UUID userId,
                                               @AuthenticationPrincipal AuthPrincipal principal) {
        return access.getSkills(userId, principal.getUserId(), principal.getRole());
    }

    @GetMapping("/me/badges")
    @PreAuthorize(Roles.CANDIDATE)
    public List<BadgeView> ownBadges(@AuthenticationPrincipal AuthPrincipal principal,
                                     @RequestParam(defaultValue = "false") boolean includeRevoked) {
        return access.getBadges(principal.getUserId(), principal.getUserId(), includeRevoked);
    }

    @GetMapping("/{userId}/badges")
    @PreAuthorize("isAuthenticated()")
    public List<BadgeView> profileBadges(@PathVariable UUID userId,
                                         @RequestParam(defaultValue = "false") boolean includeRevoked,
                                         @AuthenticationPrincipal AuthPrincipal principal) {
        return access.getBadges(userId, principal.getUserId(), includeRevoked);
    }

    @GetMapping("/me/composite")
    @PreAuthorize(Roles.CANDIDATE)
    public CompositeIndexView ownComposite(@AuthenticationPrincipal AuthPrincipal principal) {
        UUID me = principal.getUserId();
        // Kiểm quyền xem trong giao dịch ngắn trước khi gọi HTTP sang learning-service.
        access.requireVisible(me, me);
        return compositeIndex.compute(me);
    }

    @GetMapping("/{userId}/composite")
    @PreAuthorize("isAuthenticated()")
    public CompositeIndexView profileComposite(@PathVariable UUID userId,
                                               @AuthenticationPrincipal AuthPrincipal principal) {
        access.requireVisible(userId, principal.getUserId());
        return compositeIndex.compute(userId);
    }

    @PostMapping("/me/skills/recompute")
    @PreAuthorize(Roles.CANDIDATE)
    public List<SkillProfileView> recomputeOwnSkills(@AuthenticationPrincipal AuthPrincipal principal) {
        return skills.recomputeSkills(principal.getUserId());
    }

    @PutMapping("/me/self-skills")
    @PreAuthorize(Roles.CANDIDATE)
    public List<SkillProfileView> replaceSelfSkills(@AuthenticationPrincipal AuthPrincipal principal,
                                                   @RequestBody List<SelfSkillRequest> request) {
        return skills.replaceSelfSkills(principal.getUserId(), request);
    }
}
