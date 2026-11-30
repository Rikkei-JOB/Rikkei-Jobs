package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.profile.repository.PublicCandidateQueryRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * DN-03: danh sách ứng viên đang công khai hồ sơ, dùng cho màn tìm ứng viên của company-service.
 *
 * <p>Không phân trang: company-service phải tính điểm khớp cho cả tập rồi mới sắp xếp được, nên phân trang ở đây
 * sẽ cho ra thứ tự sai. Thay vào đó nhận {@code limit} và báo {@code truncated} khi tập thật lớn hơn.
 */
@RestController
@RequestMapping("/internal/profiles")
public class InternalPublicCandidateController {

    /** Trần cứng, không cho người gọi vượt qua dù truyền limit lớn hơn. */
    private static final int MAX_LIMIT = 500;

    public record Candidate(UUID userId, String fullName, String avatarUrl, String headline,
                            String program, String className, List<PublicCandidateQueryRepository.Skill> skills) {}

    public record PublicCandidates(List<Candidate> items, int total, boolean truncated) {}

    private final PublicCandidateQueryRepository candidates;
    private final String key;

    public InternalPublicCandidateController(PublicCandidateQueryRepository candidates,
        @Value("${app.profile.internal-service-key:}") String key) {
        this.candidates = candidates;
        this.key = key;
    }

    @GetMapping("/public-candidates")
    @PreAuthorize("isAuthenticated()")
    public PublicCandidates publicCandidates(
        @RequestParam(name = "skillIds", required = false) List<UUID> skillIds,
        @RequestParam(name = "userIds", required = false) List<UUID> userIds,
        @RequestParam(name = "limit", required = false, defaultValue = "500") int limit,
        @RequestHeader(value = "X-Internal-Key", required = false) String provided) {

        if (key == null || key.isBlank() || provided == null || !MessageDigest.isEqual(
            key.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service key");
        }

        int capped = Math.clamp(limit, 1, MAX_LIMIT);
        PublicCandidateQueryRepository.Result result =
            candidates.findPublicCandidates(distinct(skillIds), distinct(userIds), capped);
        List<Candidate> items = result.items().stream()
            .map(c -> new Candidate(c.userId(), c.fullName(), c.avatarUrl(), c.headline(),
                c.program(), c.className(), c.skills()))
            .toList();
        return new PublicCandidates(items, items.size(), result.truncated());
    }

    /** Tham số trùng lặp hoặc không tồn tại không phải lỗi: bỏ trùng rồi để truy vấn tự lọc. */
    private static Set<UUID> distinct(List<UUID> values) {
        return values == null ? Set.of() : new LinkedHashSet<>(values);
    }
}
