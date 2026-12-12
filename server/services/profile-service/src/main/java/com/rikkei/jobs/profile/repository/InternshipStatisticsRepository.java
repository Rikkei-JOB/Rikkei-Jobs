package com.rikkei.jobs.profile.repository;

import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.profile.dto.InternshipDetailResponse.*;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class InternshipStatisticsRepository {
  private final NamedParameterJdbcTemplate jdbc;

  public Map<UUID, Summary> summary(Collection<UUID> ids) {
    if (ids.isEmpty()) return Map.of();
    Map<UUID, Summary> result = new HashMap<>();
    jdbc.query(
        "SELECT internship_id,COUNT(*) AS total,AVG(accepted_score) AS mean FROM"
            + " profile.internship_tasks WHERE internship_id IN (:ids) AND accepted_at IS NOT NULL"
            + " GROUP BY internship_id",
        Map.of("ids", ids),
        rs -> {
          var mean = rs.getBigDecimal("mean");
          result.put(
              rs.getObject("internship_id", UUID.class),
              new Summary(
                  rs.getLong("total"),
                  mean == null ? null : mean.setScale(2, RoundingMode.HALF_UP)));
        });
    return result;
  }

  public List<WeeklyAcceptedTasks> weeks(UUID id) {
    return jdbc.query(
        "SELECT CAST(date_trunc('week', accepted_at AT TIME ZONE 'Asia/Ho_Chi_Minh') AS date) AS"
            + " week_start,COUNT(*) AS total FROM profile.internship_tasks WHERE internship_id=:id"
            + " AND accepted_at IS NOT NULL GROUP BY week_start ORDER BY week_start",
        Map.of("id", id),
        (rs, n) ->
            new WeeklyAcceptedTasks(rs.getDate("week_start").toLocalDate(), rs.getLong("total")));
  }

  public PageResponse<AcceptedTask> acceptedTasks(UUID id, int page, int size) {
    var params = Map.of("id", id, "limit", size, "offset", (long) (page - 1) * size);
    long total =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM profile.internship_tasks WHERE internship_id=:id AND accepted_at"
                + " IS NOT NULL",
            params,
            Long.class);
    var items =
        jdbc.query(
            "SELECT id,title,accepted_score,accepted_at FROM profile.internship_tasks WHERE"
                + " internship_id=:id AND accepted_at IS NOT NULL ORDER BY accepted_at DESC,id"
                + " LIMIT :limit OFFSET :offset",
            params,
            (rs, n) ->
                new AcceptedTask(
                    rs.getObject("id", UUID.class),
                    rs.getString("title"),
                    rs.getBigDecimal("accepted_score"),
                    rs.getTimestamp("accepted_at").toInstant()));
    return new PageResponse<>(items, total, page, size);
  }
}
