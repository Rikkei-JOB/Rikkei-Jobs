package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.util.UpskillingFilter;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Truy vấn bước 1 của danh sách đào tạo bổ sung: lấy một trang userId theo bộ lọc kèm tổng số.
 * SQL thuần, chạy được trên cả PostgreSQL và H2 (MODE=PostgreSQL). Mọi điều kiện lọc là mệnh đề
 * EXISTS nên không làm nhân đôi dòng ứng viên.
 */
@Repository
public class UpskillingQueryRepository {

    /** Một trang userId (đã sắp xếp) và tổng số ứng viên khớp bộ lọc, không phụ thuộc trang. */
    public record UserPage(List<UUID> userIds, long total) {}

    /** Một dòng ghi danh của ứng viên. */
    public record EnrollmentRow(
            UUID userId,
            String lmsCourseId,
            UUID skillId,
            String status,
            int progress,
            BigDecimal score,
            Instant enrolledAt) {}

    /** Mục tiêu hiện hành; name chỉ có khi là vị trí mẫu (JD không gọi HTTP nên name = null). */
    public record TargetRow(UUID userId, TargetType type, UUID id, String name) {}

    /** Một dòng khoảng thiếu của mục tiêu hiện hành (gap = 0 nghĩa là đã đạt). */
    public record GapRow(UUID userId, UUID skillId, BigDecimal gap) {}

    /** Số ứng viên (thuộc tập danh sách) đang thiếu một kỹ năng ở mục tiêu hiện hành. */
    public record MissingSkillCount(UUID skillId, long candidateCount) {}

    private static final String FROM_CLAUSE = " FROM learning.candidate_cohorts c";

    private final NamedParameterJdbcTemplate jdbc;

    public UpskillingQueryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param page số trang bắt đầu từ 1
     * @param size số dòng mỗi trang
     */
    public UserPage findUserPage(UpskillingFilter filter, int page, int size) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String where = buildWhere(filter, params);

        Long total =
                jdbc.queryForObject("SELECT COUNT(*)" + FROM_CLAUSE + where, params, Long.class);

        MapSqlParameterSource pageParams = new MapSqlParameterSource(params.getValues());
        pageParams.addValue("size", size);
        pageParams.addValue("offset", (long) (page - 1) * size);
        List<UUID> ids =
                jdbc.query(
                        "SELECT c.user_id"
                                + FROM_CLAUSE
                                + where
                                + " ORDER BY c.full_name ASC, c.user_id ASC"
                                + " LIMIT :size OFFSET :offset",
                        pageParams,
                        (rs, i) -> rs.getObject(1, UUID.class));
        return new UserPage(ids, total == null ? 0 : total);
    }

    /**
     * Mọi userId khớp bộ lọc (không phân trang), cùng WHERE và thứ tự với {@link #findUserPage}.
     * Dùng cho export; {@code limit <= 0} trả danh sách rỗng và không truy vấn.
     */
    public List<UUID> findUserIds(UpskillingFilter filter, int limit) {
        if (limit <= 0) {
            return new ArrayList<>();
        }
        MapSqlParameterSource params = new MapSqlParameterSource();
        String where = buildWhere(filter, params);
        params.addValue("limit", limit);
        return jdbc.query(
                "SELECT c.user_id"
                        + FROM_CLAUSE
                        + where
                        + " ORDER BY c.full_name ASC, c.user_id ASC"
                        + " LIMIT :limit",
                params,
                (rs, i) -> rs.getObject(1, UUID.class));
    }

    /** Tổng số ứng viên khớp bộ lọc (cùng WHERE với danh sách). */
    public long countUsers(UpskillingFilter filter) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String where = buildWhere(filter, params);
        Long total =
                jdbc.queryForObject("SELECT COUNT(*)" + FROM_CLAUSE + where, params, Long.class);
        return total == null ? 0 : total;
    }

    /** Số ứng viên (có cohort và ghi danh) có ít nhất một ghi danh ENROLLED hoặc IN_PROGRESS. */
    public long countLearning() {
        Long n =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM learning.candidate_cohorts c"
                                + " WHERE EXISTS (SELECT 1 FROM learning.enrollments e"
                                + " WHERE e.user_id = c.user_id"
                                + " AND e.status IN ('ENROLLED', 'IN_PROGRESS'))",
                        new MapSqlParameterSource(),
                        Long.class);
        return n == null ? 0 : n;
    }

    /** Số ứng viên có ghi danh và mọi ghi danh đều COMPLETED. */
    public long countCompleted() {
        Long n =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM learning.candidate_cohorts c"
                                + " WHERE EXISTS (SELECT 1 FROM learning.enrollments e0"
                                + " WHERE e0.user_id = c.user_id)"
                                + " AND NOT EXISTS (SELECT 1 FROM learning.enrollments e1"
                                + " WHERE e1.user_id = c.user_id AND e1.status <> 'COMPLETED')",
                        new MapSqlParameterSource(),
                        Long.class);
        return n == null ? 0 : n;
    }

    /**
     * Mỗi kỹ năng còn thiếu (gap > 0, chỉ mục tiêu hiện hành) kèm số ứng viên khác nhau; sắp theo số
     * ứng viên giảm dần rồi skill_id tăng dần. Không giới hạn số dòng.
     */
    public List<MissingSkillCount> missingSkillCounts() {
        return jdbc.query(
                "SELECT g.skill_id, COUNT(DISTINCT g.user_id) AS candidate_count"
                        + " FROM learning.gap_results g"
                        + " JOIN learning.candidate_targets t ON t.user_id = g.user_id"
                        + " JOIN learning.candidate_cohorts c ON c.user_id = g.user_id"
                        + " WHERE g.gap > 0"
                        + " AND ((g.target_type = 'POSITION' AND t.position_id = g.target_id)"
                        + " OR (g.target_type = 'JOB' AND t.job_id = g.target_id))"
                        + " AND EXISTS (SELECT 1 FROM learning.enrollments e"
                        + " WHERE e.user_id = g.user_id)"
                        + " GROUP BY g.skill_id"
                        + " ORDER BY candidate_count DESC, g.skill_id ASC",
                new MapSqlParameterSource(),
                (rs, i) ->
                        new MissingSkillCount(
                                rs.getObject("skill_id", UUID.class), rs.getLong("candidate_count")));
    }

    /** Dựng mệnh đề WHERE dùng chung cho câu dữ liệu và câu đếm. */
    private String buildWhere(UpskillingFilter filter, MapSqlParameterSource params) {
        StringBuilder where = new StringBuilder();
        // Chỉ ứng viên có ít nhất một ghi danh.
        where.append(
                " WHERE EXISTS (SELECT 1 FROM learning.enrollments e0 WHERE e0.user_id = c.user_id)");
        if (filter.classCode() != null) {
            where.append(" AND lower(c.class_code) = lower(:classCode)");
            params.addValue("classCode", filter.classCode());
        }
        if (filter.courseName() != null) {
            where.append(" AND lower(c.course_name) = lower(:courseName)");
            params.addValue("courseName", filter.courseName());
        }
        if (filter.status() != null) {
            where.append(
                    " AND EXISTS (SELECT 1 FROM learning.enrollments e1"
                            + " WHERE e1.user_id = c.user_id AND e1.status = :status)");
            params.addValue("status", filter.status().name());
        }
        if (filter.skillId() != null) {
            // Chỉ tính ảnh chụp của mục tiêu hiện hành (candidate_targets), và chỉ khi còn thiếu (gap > 0).
            where.append(
                    " AND EXISTS (SELECT 1 FROM learning.gap_results g"
                            + " JOIN learning.candidate_targets t ON t.user_id = g.user_id"
                            + " WHERE g.user_id = c.user_id AND g.skill_id = :skillId AND g.gap > 0"
                            + " AND ((g.target_type = 'POSITION' AND t.position_id = g.target_id)"
                            + " OR (g.target_type = 'JOB' AND t.job_id = g.target_id)))");
            params.addValue("skillId", filter.skillId());
        }
        return where.toString();
    }

    /** Ghi danh theo từng người, mới nhất trước. Tập rỗng thì không chạy truy vấn. */
    public Map<UUID, List<EnrollmentRow>> enrollmentsByUser(Collection<UUID> userIds) {
        Map<UUID, List<EnrollmentRow>> result = new HashMap<>();
        if (userIds.isEmpty()) {
            return result;
        }
        jdbc.query(
                "SELECT e.user_id, e.lms_course_id, e.skill_id, e.status, e.progress, e.score,"
                        + " e.enrolled_at FROM learning.enrollments e WHERE e.user_id IN (:ids)"
                        + " ORDER BY e.enrolled_at DESC, e.id",
                new MapSqlParameterSource("ids", userIds),
                rs -> {
                    UUID userId = rs.getObject("user_id", UUID.class);
                    java.sql.Timestamp at = rs.getTimestamp("enrolled_at");
                    result.computeIfAbsent(userId, k -> new ArrayList<>())
                            .add(
                                    new EnrollmentRow(
                                            userId,
                                            rs.getString("lms_course_id"),
                                            rs.getObject("skill_id", UUID.class),
                                            rs.getString("status"),
                                            rs.getInt("progress"),
                                            rs.getBigDecimal("score"),
                                            at == null ? null : at.toInstant()));
                });
        return result;
    }

    /** Mục tiêu hiện hành của từng người; người chưa chọn mục tiêu không có trong map. */
    public Map<UUID, TargetRow> targetsByUser(Collection<UUID> userIds) {
        Map<UUID, TargetRow> result = new HashMap<>();
        if (userIds.isEmpty()) {
            return result;
        }
        jdbc.query(
                "SELECT t.user_id, t.position_id, t.job_id, p.name AS position_name"
                        + " FROM learning.candidate_targets t"
                        + " LEFT JOIN learning.target_positions p ON p.id = t.position_id"
                        + " WHERE t.user_id IN (:ids)",
                new MapSqlParameterSource("ids", userIds),
                rs -> {
                    UUID userId = rs.getObject("user_id", UUID.class);
                    UUID positionId = rs.getObject("position_id", UUID.class);
                    if (positionId != null) {
                        result.put(
                                userId,
                                new TargetRow(
                                        userId,
                                        TargetType.POSITION,
                                        positionId,
                                        rs.getString("position_name")));
                    } else {
                        result.put(
                                userId,
                                new TargetRow(
                                        userId,
                                        TargetType.JOB,
                                        rs.getObject("job_id", UUID.class),
                                        null));
                    }
                });
        return result;
    }

    /** Mọi dòng khoảng thiếu (kể cả gap = 0) của mục tiêu hiện hành; bỏ ảnh chụp của mục tiêu cũ. */
    public Map<UUID, List<GapRow>> gapsByUser(Collection<UUID> userIds) {
        Map<UUID, List<GapRow>> result = new HashMap<>();
        if (userIds.isEmpty()) {
            return result;
        }
        jdbc.query(
                "SELECT g.user_id, g.skill_id, g.gap FROM learning.gap_results g"
                        + " JOIN learning.candidate_targets t ON t.user_id = g.user_id"
                        + " WHERE g.user_id IN (:ids)"
                        + " AND ((g.target_type = 'POSITION' AND t.position_id = g.target_id)"
                        + " OR (g.target_type = 'JOB' AND t.job_id = g.target_id))",
                new MapSqlParameterSource("ids", userIds),
                rs -> {
                    UUID userId = rs.getObject("user_id", UUID.class);
                    result.computeIfAbsent(userId, k -> new ArrayList<>())
                            .add(
                                    new GapRow(
                                            userId,
                                            rs.getObject("skill_id", UUID.class),
                                            rs.getBigDecimal("gap")));
                });
        return result;
    }

    /** Tên khoá học theo mã LMS (lấy tên nhỏ nhất theo thứ tự chữ nếu một mã có nhiều tên). */
    public Map<String, String> courseNamesByLmsCourseId(Collection<String> lmsCourseIds) {
        Map<String, String> result = new LinkedHashMap<>();
        if (lmsCourseIds.isEmpty()) {
            return result;
        }
        jdbc.query(
                "SELECT lms_course_id, MIN(course_name) AS course_name"
                        + " FROM learning.skill_course_mappings WHERE lms_course_id IN (:ids)"
                        + " GROUP BY lms_course_id",
                new MapSqlParameterSource("ids", lmsCourseIds),
                rs -> {
                    result.put(rs.getString("lms_course_id"), rs.getString("course_name"));
                });
        return result;
    }
}
