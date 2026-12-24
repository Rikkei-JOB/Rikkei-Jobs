package com.rikkei.jobs.profile;

import static org.assertj.core.api.Assertions.*;

import com.rikkei.jobs.profile.entity.Internship;
import com.rikkei.jobs.profile.repository.InternshipStatisticsRepository;
import com.rikkei.jobs.profile.service.InternshipStatisticsService;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@Testcontainers(disabledWithoutDocker = true)
class InternshipStatisticsApiTest {
  @Container static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:16-alpine");
  JdbcTemplate jdbc;
  InternshipStatisticsService service;
  UUID id;

  @BeforeEach
  void setup() {
    jdbc =
        new JdbcTemplate(
            new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword()));
    jdbc.execute("CREATE SCHEMA IF NOT EXISTS profile");
    jdbc.execute(
        "CREATE TABLE IF NOT EXISTS profile.internship_tasks(id uuid primary key,internship_id"
            + " uuid,title text,accepted_score numeric,accepted_at timestamptz)");
    id = UUID.randomUUID();
    service =
        new InternshipStatisticsService(
            new InternshipStatisticsRepository(new NamedParameterJdbcTemplate(jdbc)));
  }

  void task(String score, String at) {
    jdbc.update(
        "INSERT INTO profile.internship_tasks VALUES (?,?,?,?::numeric,?::timestamptz)",
        UUID.randomUUID(),
        id,
        "Task",
        score,
        at);
  }

  Internship period() {
    var p = new Internship();
    p.setId(id);
    p.setStartDate(LocalDate.parse("2026-09-07"));
    p.setEndDate(LocalDate.parse("2026-10-30"));
    p.setFinalScore(java.math.BigDecimal.valueOf(8.5));
    return p;
  }

  @Test
  void averagesOnlyAcceptedScoredTasksAndPaginatesWithoutChangingSummary() {
    task("9", "2026-09-25T17:00:00+07:00");
    task("8", "2026-10-09T17:00:00+07:00");
    task("8.5", "2026-10-23T17:00:00+07:00");
    assertThat(service.summary(List.of(id)).get(id).provisionalScore())
        .isEqualByComparingTo("8.50");
    task(null, "2026-10-23T18:00:00+07:00");
    task("0", "2026-10-23T19:00:00+07:00");
    task("10", null);
    assertThat(service.summary(List.of(id)).get(id).acceptedTaskCount()).isEqualTo(5);
    assertThat(service.summary(List.of(id)).get(id).provisionalScore())
        .isEqualByComparingTo("6.38");
    assertThat(service.acceptedTasks(id, 1, 2).items()).hasSize(2);
    assertThat(service.acceptedTasks(id, 2, 2).total()).isEqualTo(5);
  }

  @Test
  void fillsEmptyWeeksAndUsesVietnamMonday() {
    task("9", "2026-09-25T17:00:00+07:00");
    task("8", "2026-10-09T17:00:00+07:00");
    task("8.5", "2026-10-23T17:00:00+07:00");
    var weeks = service.weeks(period(), LocalDate.parse("2026-12-12"));
    assertThat(weeks).hasSize(8);
    assertThat(weeks.stream().mapToLong(w -> w.acceptedTaskCount()).sum()).isEqualTo(3);
    assertThat(weeks.get(0).acceptedTaskCount()).isZero();
    assertThat(weeks.get(2).acceptedTaskCount()).isEqualTo(1);
    task(null, "2026-09-27T18:00:00Z");
    assertThat(service.weeks(period(), LocalDate.parse("2026-12-12")).get(3).acceptedTaskCount())
        .isEqualTo(1);
  }

  @Test
  void handlesNullScoreFutureAndTasksOutsidePeriod() {
    var p = period();
    p.setFinalScore(null);
    p.setStartDate(LocalDate.parse("2027-01-01"));
    assertThat(service.weeks(p, LocalDate.parse("2026-12-12"))).isEmpty();
    task(null, "2026-09-01T00:00:00Z");
    assertThat(service.summary(List.of(id)).get(id).provisionalScore()).isNull();
    assertThat(service.weeks(p, LocalDate.parse("2026-12-12")).getFirst().weekStart())
        .isEqualTo(LocalDate.parse("2026-08-31"));
  }
}
