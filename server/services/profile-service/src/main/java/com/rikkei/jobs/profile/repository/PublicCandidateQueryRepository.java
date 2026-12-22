package com.rikkei.jobs.profile.repository;

import static com.rikkei.jobs.profile.util.PublicContactRedactor.redact;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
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
            rs.getObject("user_id", UUID.class), redact(rs.getString("full_name")), rs.getString("avatar_url"),
            redact(rs.getString("headline")), rs.getString("program"), rs.getString("class_code"), List.of()),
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

    /**
     * NT-16: một người thay đổi (sửa hồ sơ, công khai, rút, duyệt, tính lại điểm kỹ năng).
     * {@code publicCandidate = false} nghĩa là người này không còn (hoặc chưa) công khai: company-service bỏ khỏi bản sao.
     */
    public record Change(UUID userId, Instant changedAt, boolean publicCandidate, String fullName, String avatarUrl,
                         String headline, String program, String className, List<Skill> skills) {}

    public record Changes(List<Change> items, boolean hasMore) {}

    /**
     * NT-16: những người thay đổi kể từ mốc ({@code since}, {@code afterUserId}), xếp theo thời điểm thay đổi rồi theo id
     * để lấy tiếp trang sau không bỏ sót người có cùng thời điểm (seed tạo cả nghìn hồ sơ trong một transaction).
     * Thời điểm thay đổi = muộn nhất của candidate_profiles.updated_at và skill_profile_states.skills_changed_at.
     */
    public Changes findChanges(Instant since, UUID afterUserId, int limit) {
        Timestamp from = Timestamp.from(since);
        UUID after = afterUserId == null ? new UUID(0, 0) : afterUserId;
        String sql = """
            select l.user_id, l.changed_at, p.full_name, p.avatar_url, p.headline, p.program, p.class_code,
                   case when v.user_id is null then false else true end as public_candidate
            from (
                select c.user_id, max(c.changed_at) as changed_at
                from (
                    select user_id, updated_at as changed_at from profile.candidate_profiles where updated_at >= ?
                    union all
                    select user_id, skills_changed_at from profile.skill_profile_states where skills_changed_at >= ?
                ) c
                group by c.user_id
            ) l
            left join profile.candidate_profiles p on p.user_id = l.user_id
            left join profile.public_candidate_ids v on v.user_id = l.user_id
            where l.changed_at > ? or (l.changed_at = ? and l.user_id > ?)
            order by l.changed_at, l.user_id
            limit ?
            """;
        List<Change> rows = jdbc.query(sql, (rs, i) -> new Change(rs.getObject("user_id", UUID.class),
                rs.getTimestamp("changed_at").toInstant(), rs.getBoolean("public_candidate"), redact(rs.getString("full_name")),
                rs.getString("avatar_url"), redact(rs.getString("headline")), rs.getString("program"), rs.getString("class_code"),
                List.of()),
            from, from, from, from, after, limit + 1);
        boolean hasMore = rows.size() > limit;
        List<Change> kept = hasMore ? rows.subList(0, limit) : rows;
        List<UUID> publicIds = kept.stream().filter(Change::publicCandidate).map(Change::userId).toList();
        Map<UUID, List<Skill>> skills = publicIds.isEmpty() ? Map.of() : loadSkills(publicIds);
        List<Change> items = kept.stream()
            .map(c -> c.publicCandidate()
                ? new Change(c.userId(), c.changedAt(), true, c.fullName(), c.avatarUrl(), c.headline(), c.program(),
                    c.className(), skills.getOrDefault(c.userId(), List.of()))
                // Người không công khai: chỉ cần id để company-service gỡ khỏi bản sao, không gửi thông tin hồ sơ.
                : new Change(c.userId(), c.changedAt(), false, null, null, null, null, null, List.of()))
            .toList();
        return new Changes(items, hasMore);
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
