package com.rikkei.jobs.company.repository;

import com.rikkei.jobs.company.client.PublicCandidateClient.Change;
import com.rikkei.jobs.company.util.SearchText;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * NT-16: bản sao ứng viên công khai (candidate_index) và bộ đệm điểm khớp (match_scores) cho màn tìm ứng viên.
 * Mọi thao tác đi theo lô (IN theo từng khối) để không có N+1, và chỉ đọc các cột cần cho thẻ ứng viên.
 */
@Repository
@RequiredArgsConstructor
public class CandidateIndexRepository {

    private static final String STATE_ID = "PUBLIC";
    /** Số tham số tối đa trong một mệnh đề IN; PostgreSQL và H2 đều chịu được, nhỏ để câu lệnh không quá dài. */
    private static final int CHUNK = 500;

    private final JdbcTemplate jdbc;

    public record SyncState(Instant syncedUntil, UUID lastUserId, Instant checkedAt) {}

    /** Một dòng điểm khớp đã tính, để ghi vào match_scores. */
    public record ScoreRow(UUID userId, int score, String detail) {}

    /** Một thẻ trên trang kết quả: điểm và giải thích từ match_scores, thông tin hiển thị từ bản sao. */
    public record CardRow(UUID userId, int score, String detail, String fullName, String avatarUrl, String headline,
                          String program, String className) {}

    /**
     * Bộ lọc màn tìm; {@code shortlistOnly} = tab "Quan tâm" của DN-03.
     * {@code skillThresholds}: ứng viên phải đạt MỌI kỹ năng đã chọn, mỗi kỹ năng với điểm xác thực ≥ ngưỡng
     * (kỹ năng JD yêu cầu: điểm tối thiểu của JD; kỹ năng JD không yêu cầu: chỉ cần có điểm xác thực).
     */
    public record Filter(UUID jobId, Integer minScore, Map<UUID, BigDecimal> skillThresholds, String query,
                         boolean shortlistOnly) {}

    // ---------- Mốc đồng bộ ----------

    public Optional<SyncState> state() {
        return jdbc.query("select synced_until, last_user_id, checked_at from company.candidate_sync_state where id = ?",
            (rs, i) -> new SyncState(rs.getTimestamp("synced_until").toInstant(),
                rs.getObject("last_user_id", UUID.class), rs.getTimestamp("checked_at").toInstant()),
            STATE_ID).stream().findFirst();
    }

    public void saveState(Instant syncedUntil, UUID lastUserId, Instant checkedAt) {
        int updated = jdbc.update("update company.candidate_sync_state set synced_until = ?, last_user_id = ?, checked_at = ?"
            + " where id = ?", Timestamp.from(syncedUntil), lastUserId, Timestamp.from(checkedAt), STATE_ID);
        if (updated == 0) {
            jdbc.update("insert into company.candidate_sync_state (id, synced_until, last_user_id, checked_at)"
                + " values (?, ?, ?, ?)", STATE_ID, Timestamp.from(syncedUntil), lastUserId, Timestamp.from(checkedAt));
        }
    }

    // ---------- Bản sao ứng viên ----------

    /**
     * Ghi một lô thay đổi: thay hẳn dòng của người còn công khai, gỡ người không còn công khai, và đánh dấu stale mọi
     * dòng điểm khớp của những người này (điểm kỹ năng có thể đã đổi) để lần tìm sau chỉ tính lại đúng các dòng đó.
     */
    public int apply(List<Change> incoming) {
        List<Change> changes = withoutUnchanged(latestPerUser(incoming));
        if (changes.isEmpty()) {
            return 0;
        }
        List<UUID> ids = changes.stream().map(Change::userId).toList();
        for (List<UUID> chunk : chunks(ids)) {
            // Xoá cả kỹ năng (khoá ngoại ON DELETE CASCADE) rồi chèn lại: đơn giản và chạy được trên cả H2.
            jdbc.update("delete from company.candidate_index where user_id in (" + marks(chunk.size()) + ")",
                chunk.toArray());
            jdbc.update("update company.match_scores set stale = true where user_id in (" + marks(chunk.size()) + ")",
                chunk.toArray());
        }
        List<Change> visible = changes.stream().filter(Change::publicCandidate).toList();
        jdbc.batchUpdate("insert into company.candidate_index (user_id, full_name, avatar_url, headline, program,"
                + " class_name, sort_name, search_text, changed_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            visible.stream().map(c -> new Object[] {c.userId(), c.fullName(), c.avatarUrl(), c.headline(), c.program(),
                c.className(), c.fullName() == null ? "" : c.fullName().toLowerCase(java.util.Locale.ROOT),
                truncate(SearchText.normalize(c.fullName()) + " " + SearchText.normalize(c.headline()), 600),
                Timestamp.from(c.changedAt())}).toList());
        List<Object[]> skills = new ArrayList<>();
        for (Change c : visible) {
            c.verifiedScores().forEach((skillId, score) -> skills.add(new Object[] {c.userId(), skillId, score}));
        }
        jdbc.batchUpdate("insert into company.candidate_index_skills (user_id, skill_id, verified_score) values (?, ?, ?)",
            skills);
        return changes.size();
    }

    /**
     * Bỏ các dòng bản sao đã phản ánh: người công khai đã có trong bản sao với thời điểm thay đổi bằng hoặc mới hơn, và
     * người không công khai mà bản sao vốn không có. Nhờ vậy đọc chồng (overlap) không ghi thừa, không làm stale điểm khớp.
     */
    private List<Change> withoutUnchanged(List<Change> changes) {
        if (changes.isEmpty()) {
            return changes;
        }
        Map<UUID, Instant> indexed = new HashMap<>();
        for (List<UUID> chunk : chunks(changes.stream().map(Change::userId).toList())) {
            jdbc.query("select user_id, changed_at from company.candidate_index where user_id in (" + marks(chunk.size())
                    + ")",
                rs -> {
                    indexed.put(rs.getObject("user_id", UUID.class), rs.getTimestamp("changed_at").toInstant());
                }, chunk.toArray());
        }
        return changes.stream()
            .filter(c -> c.publicCandidate()
                ? !(indexed.containsKey(c.userId()) && !indexed.get(c.userId()).isBefore(c.changedAt()))
                : indexed.containsKey(c.userId()))
            .toList();
    }

    // ---------- Bộ đệm điểm khớp ----------

    /** Người trong bản sao chưa có điểm khớp với JD này, hoặc có nhưng đã stale (JD hay điểm kỹ năng vừa đổi). */
    public List<UUID> usersNeedingScore(UUID jobId) {
        return jdbc.queryForList("""
            select c.user_id from company.candidate_index c
            left join company.match_scores m on m.job_id = ? and m.user_id = c.user_id
            where m.user_id is null or m.stale = true
            """, UUID.class, jobId);
    }

    /**
     * NT-16: JD đang tuyển (APPROVED, có kỹ năng) còn người trong bản sao chưa có điểm khớp hoặc điểm đã stale.
     * Tác vụ nền tính sẵn cho các JD này để HR không phải chờ lần tính đầu.
     */
    public List<UUID> jobsNeedingScores() {
        return jdbc.queryForList("""
            select j.id from company.jobs j
            where j.status = 'APPROVED'
              and exists (select 1 from company.job_skills js where js.job_id = j.id)
              and exists (
                  select 1 from company.candidate_index c
                  where not exists (select 1 from company.match_scores m
                                    where m.job_id = j.id and m.user_id = c.user_id and m.stale = false))
            order by j.updated_at desc
            """, UUID.class);
    }

    public Map<UUID, Map<UUID, BigDecimal>> verifiedScores(Collection<UUID> userIds) {
        Map<UUID, Map<UUID, BigDecimal>> byUser = new HashMap<>();
        for (List<UUID> chunk : chunks(List.copyOf(userIds))) {
            jdbc.query("select user_id, skill_id, verified_score from company.candidate_index_skills where user_id in ("
                    + marks(chunk.size()) + ")",
                rs -> {
                    byUser.computeIfAbsent(rs.getObject("user_id", UUID.class), k -> new HashMap<>())
                        .put(rs.getObject("skill_id", UUID.class), rs.getBigDecimal("verified_score"));
                }, chunk.toArray());
        }
        return byUser;
    }

    /** Thay các dòng điểm khớp của JD cho những người vừa tính lại (stale = false). */
    public void replaceScores(UUID jobId, List<ScoreRow> rows, Instant computedAt) {
        List<UUID> ids = rows.stream().map(ScoreRow::userId).toList();
        for (List<UUID> chunk : chunks(ids)) {
            List<Object> args = new ArrayList<>();
            args.add(jobId);
            args.addAll(chunk);
            jdbc.update("delete from company.match_scores where job_id = ? and user_id in (" + marks(chunk.size()) + ")",
                args.toArray());
        }
        Timestamp at = Timestamp.from(computedAt);
        jdbc.batchUpdate("insert into company.match_scores (job_id, user_id, score, detail, stale, computed_at)"
                + " values (?, ?, ?, ?, false, ?)",
            rows.stream().map(r -> new Object[] {jobId, r.userId(), r.score(), r.detail(), at}).toList());
    }

    // ---------- Trang kết quả ----------

    public long count(Filter filter) {
        List<Object> args = new ArrayList<>();
        String where = where(filter, args);
        Long total = jdbc.queryForObject("select count(*) from company.match_scores m"
            + " join company.candidate_index c on c.user_id = m.user_id " + where, Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    /**
     * Một trang thẻ, sắp như DN-03: điểm giảm dần, cùng điểm thì theo tên (không phân biệt hoa thường) rồi theo id.
     * Chỉ mục match_scores(job_id, score DESC, user_id) cho phép đọc theo điểm mà không sắp cả tập.
     */
    public List<CardRow> page(Filter filter, long offset, int limit) {
        List<Object> args = new ArrayList<>();
        String where = where(filter, args);
        args.add(limit);
        args.add(offset);
        return jdbc.query("select m.user_id, m.score, m.detail, c.full_name, c.avatar_url, c.headline, c.program,"
                + " c.class_name from company.match_scores m join company.candidate_index c on c.user_id = m.user_id "
                + where + " order by m.score desc, c.sort_name, m.user_id limit ? offset ?",
            (rs, i) -> new CardRow(rs.getObject("user_id", UUID.class), rs.getInt("score"), rs.getString("detail"),
                rs.getString("full_name"), rs.getString("avatar_url"), rs.getString("headline"),
                rs.getString("program"), rs.getString("class_name")),
            args.toArray());
    }

    private static String where(Filter filter, List<Object> args) {
        StringBuilder sql = new StringBuilder("where m.job_id = ? and m.stale = false");
        args.add(filter.jobId());
        if (filter.minScore() != null) {
            sql.append(" and m.score >= ?");
            args.add(filter.minScore());
        }
        if (filter.skillThresholds() != null) {
            // Mỗi kỹ năng đã chọn là một điều kiện: đạt tất cả, không phải "có ít nhất một".
            filter.skillThresholds().forEach((skillId, threshold) -> {
                sql.append(" and exists (select 1 from company.candidate_index_skills s where s.user_id = m.user_id"
                    + " and s.skill_id = ? and s.verified_score >= ?)");
                args.add(skillId);
                args.add(threshold);
            });
        }
        if (filter.query() != null && !filter.query().isBlank()) {
            sql.append(" and c.search_text like ? escape '\\'");
            args.add(SearchText.containsPattern(filter.query()));
        }
        if (filter.shortlistOnly()) {
            sql.append(" and m.user_id in (select s.user_id from company.shortlists s where s.job_id = ?)");
            args.add(filter.jobId());
        }
        return sql.toString();
    }

    /** Một người có thể xuất hiện nhiều lần trong một lô (đổi hồ sơ rồi đổi điểm): giữ lần muộn nhất. */
    private static List<Change> latestPerUser(List<Change> changes) {
        return new ArrayList<>(changes.stream().collect(Collectors.toMap(Change::userId, c -> c,
            (a, b) -> a.changedAt().isAfter(b.changedAt()) ? a : b, java.util.LinkedHashMap::new)).values());
    }

    private static List<List<UUID>> chunks(List<UUID> ids) {
        return IntStream.range(0, (ids.size() + CHUNK - 1) / CHUNK)
            .mapToObj(i -> ids.subList(i * CHUNK, Math.min(ids.size(), (i + 1) * CHUNK)))
            .toList();
    }

    private static String marks(int count) {
        return IntStream.range(0, count).mapToObj(i -> "?").collect(Collectors.joining(","));
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
