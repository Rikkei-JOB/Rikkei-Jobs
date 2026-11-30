package com.rikkei.jobs.profile.repository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * DN-03: đọc ứng viên đang công khai hồ sơ kèm điểm kỹ năng đã xác minh, cho company-service tìm người hợp với JD.
 *
 * <p>Chỉ lấy người nằm trong view {@code public_candidate_ids} của HS-05. Không bao giờ đọc email, số điện thoại,
 * ngày sinh hay địa chỉ: UT-03 cấm đưa các trường này ra ngoài.
 */
@Repository
@RequiredArgsConstructor
public class PublicCandidateQueryRepository {

    private final JdbcTemplate jdbc;

    public record Skill(UUID skillId, BigDecimal verifiedScore) {}

    public record PublicCandidate(UUID userId, String fullName, String avatarUrl, String headline,
                                  String program, String className, List<Skill> skills) {}

    /** {@code truncated} = tập thật lớn hơn {@code limit}, giao diện sẽ nhắc HR thu hẹp bộ lọc. */
    public record Result(List<PublicCandidate> items, boolean truncated) {}

    /**
     * @param skillIds rỗng nghĩa là không lọc; có giá trị thì lấy người có ít nhất một kỹ năng trong đó
     * @param userIds  rỗng nghĩa là không lọc; dùng khi chỉ cần kiểm vài người cụ thể còn công khai hay không
     */
    public Result findPublicCandidates(Set<UUID> skillIds, Set<UUID> userIds, int limit) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
            select p.user_id, p.full_name, p.avatar_url, p.headline, p.program, p.class_code
            from profile.candidate_profiles p
            join profile.public_candidate_ids v on v.user_id = p.user_id
            where 1 = 1
            """);
        if (!userIds.isEmpty()) {
            sql.append(" and p.user_id in (").append(placeholders(userIds.size())).append(')');
            args.addAll(userIds);
        }
        if (!skillIds.isEmpty()) {
            sql.append(" and exists (select 1 from profile.skill_scores s where s.user_id = p.user_id")
               .append(" and s.verified_score is not null and s.skill_id in (")
               .append(placeholders(skillIds.size())).append("))");
            args.addAll(skillIds);
        }
        // Lấy dư một người để biết tập thật có lớn hơn limit hay không, rồi bỏ người thừa đi.
        sql.append(" order by p.full_name, p.user_id limit ?");
        args.add(limit + 1);

        List<PublicCandidate> rows = jdbc.query(sql.toString(), (rs, i) -> new PublicCandidate(
            rs.getObject("user_id", UUID.class), rs.getString("full_name"), rs.getString("avatar_url"),
            rs.getString("headline"), rs.getString("program"), rs.getString("class_code"), List.of()),
            args.toArray());

        boolean truncated = rows.size() > limit;
        List<PublicCandidate> kept = truncated ? rows.subList(0, limit) : rows;
        if (kept.isEmpty()) {
            return new Result(List.of(), truncated);
        }

        Map<UUID, List<Skill>> skillsByUser = loadSkills(kept.stream().map(PublicCandidate::userId).toList());
        List<PublicCandidate> items = kept.stream()
            .map(c -> new PublicCandidate(c.userId(), c.fullName(), c.avatarUrl(), c.headline(),
                c.program(), c.className(), skillsByUser.getOrDefault(c.userId(), List.of())))
            .toList();
        return new Result(items, truncated);
    }

    /** Trả về mọi kỹ năng đã xác minh của những người đã chọn, không chỉ các kỹ năng dùng để lọc. */
    private Map<UUID, List<Skill>> loadSkills(Collection<UUID> userIds) {
        String sql = "select user_id, skill_id, verified_score from profile.skill_scores"
            + " where verified_score is not null and user_id in (" + placeholders(userIds.size()) + ")"
            + " order by skill_id";
        Map<UUID, List<Skill>> byUser = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            byUser.computeIfAbsent(rs.getObject("user_id", UUID.class), k -> new ArrayList<>())
                .add(new Skill(rs.getObject("skill_id", UUID.class), rs.getBigDecimal("verified_score")));
        }, userIds.toArray());
        return byUser;
    }

    private static String placeholders(int count) {
        return java.util.stream.IntStream.range(0, count).mapToObj(i -> "?").collect(Collectors.joining(","));
    }
}
