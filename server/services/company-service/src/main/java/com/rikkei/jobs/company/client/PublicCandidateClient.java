package com.rikkei.jobs.company.client;

import java.math.BigDecimal;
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
}
