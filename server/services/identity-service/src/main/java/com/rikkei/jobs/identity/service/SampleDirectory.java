package com.rikkei.jobs.identity.service;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.identity.client.LmsClient;
import com.rikkei.jobs.identity.config.exception.ApiException;
import com.rikkei.jobs.identity.config.exception.ErrorCode;
import com.rikkei.jobs.identity.dto.response.LmsTicketInfo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class SampleDirectory {
    public record SampleUser(String lmsUserId, String email, String fullName, Role role) {}
    public record SamplePage(List<SampleUser> items, int total) {}

    private static final Map<String, Role> LEGACY = Map.of(
            "lms-sv-001", Role.CANDIDATE, "lms-sv-002", Role.CANDIDATE, "lms-sv-003", Role.CANDIDATE,
            "lms-mt-001", Role.MENTOR, "lms-st-001", Role.STAFF, "lms-ad-001", Role.ADMIN);
    private static final EnumSet<Role> ROLES = EnumSet.of(Role.CANDIDATE, Role.MENTOR, Role.STAFF);

    private final LmsClient lms;
    private final boolean enabled;
    private final boolean local;

    public SampleDirectory(LmsClient lms, @Value("${LMS_SAMPLE_ENABLED:false}") boolean enabled,
                           @Value("${LMS_SAMPLE_DEV_TICKETS:false}") boolean dev,
                           @Value("${LMS_SAMPLE_PROTECTED_TICKETS:false}") boolean protectedMode,
                           @Value("${app.lms.demo.hash:}") String demoHash,
                           @Value("${LMS_PORTAL_ORIGIN:}") String portal) {
        this.lms = lms;
        this.enabled = enabled;
        this.local = enabled && dev && !protectedMode && demoHash.isBlank() && portal.isBlank();
    }

    public static Role legacyRole(String id) {
        return id == null ? null : LEGACY.get(id);
    }

    public boolean enabled() {
        return enabled;
    }

    public void requireLocal() {
        if (!local) throw new ResourceNotFoundException("Không mở đăng nhập mẫu.");
    }

    private boolean valid(SampleUser user) {
        return user != null && ROLES.contains(user.role()) && user.lmsUserId() != null
                && !user.lmsUserId().isBlank() && legacyRole(user.lmsUserId()) == null
                && user.email() != null && !user.email().isBlank() && user.fullName() != null;
    }

    // Never cache membership across a Campus publication.
    public Optional<SampleUser> lookup(String id) {
        if (!enabled || id == null || id.isBlank() || id.length() > 100 || legacyRole(id) != null) {
            return Optional.empty();
        }
        return lms.sampleUsers(Map.of("id", id))
                .filter(page -> page.total() == 1 && page.items() != null && page.items().size() == 1)
                .map(page -> page.items().getFirst())
                .filter(user -> valid(user) && id.equals(user.lmsUserId()));
    }

    public SamplePage search(String q, String role, String scenario, int page, int size) {
        requireLocal();
        SamplePage result = lms.sampleUsers(Map.of("q", q, "role", role, "scenario", scenario,
                        "page", page, "size", size))
                .orElseThrow(() -> new ResourceNotFoundException("Không mở đăng nhập mẫu."));
        if (result.items() == null || result.items().size() > size || !result.items().stream().allMatch(this::valid)) {
            throw new ApiException(ErrorCode.LMS_UNAVAILABLE);
        }
        return result;
    }

    public void validateExchange(LmsTicketInfo info) {
        if (!enabled) return;
        Role legacy = legacyRole(info.getLmsUserId());
        if (legacy != null && legacy == info.getRole()) return;
        lookup(info.getLmsUserId())
                .filter(user -> user.role() == info.getRole() && user.email().equalsIgnoreCase(info.getEmail()))
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_TICKET));
    }
}
