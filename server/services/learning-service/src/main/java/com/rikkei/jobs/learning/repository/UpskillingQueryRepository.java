package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.util.UpskillingFilter;
import java.util.List;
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
}
