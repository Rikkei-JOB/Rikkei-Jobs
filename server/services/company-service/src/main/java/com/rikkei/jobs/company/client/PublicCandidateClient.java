package com.rikkei.jobs.company.client;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * DN-03: danh sách ứng viên đang công khai hồ sơ, lấy từ profile-service.
 *
 * <p>Không phân trang: phải tính điểm khớp cho cả tập rồi mới sắp xếp được, nên phân trang ở nguồn sẽ cho
 * thứ tự sai. Thay vào đó nhận trần và báo {@code truncated} khi tập thật lớn hơn.
 */
public interface PublicCandidateClient {

    /** Không bao giờ có email, số điện thoại, ngày sinh hay địa chỉ: UT-03 cấm đưa ra ngoài. */
    record Candidate(UUID userId, String fullName, String avatarUrl, String headline,
                     String program, String className, Map<UUID, BigDecimal> verifiedScores) {}

    record Result(List<Candidate> items, boolean truncated) {}

    /**
     * @param skillIds rỗng nghĩa là không lọc
     * @param userIds  rỗng nghĩa là không lọc; dùng khi chỉ cần kiểm vài người cụ thể còn công khai hay không
     */
    Result search(Set<UUID> skillIds, Set<UUID> userIds, String authorization);

    /**
     * NT-16: một người thay đổi trên profile-service. {@code publicCandidate = false}: không còn (hoặc chưa) công khai,
     * các trường hồ sơ để trống và bản sao phải gỡ người này.
     */
    record Change(UUID userId, Instant changedAt, boolean publicCandidate, String fullName, String avatarUrl,
                  String headline, String program, String className, Map<UUID, BigDecimal> verifiedScores) {}

    record Changes(List<Change> items, boolean hasMore) {}

    /** NT-16: người thay đổi sau mốc (since, afterUserId), xếp theo thời điểm thay đổi rồi id; afterUserId null = từ đầu mốc. */
    Changes changes(Instant since, UUID afterUserId, String authorization);
}
