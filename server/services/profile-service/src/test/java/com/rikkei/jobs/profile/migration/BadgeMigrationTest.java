package com.rikkei.jobs.profile.migration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Kiểm migration V25: bảng badges, user_badges và hai huy hiệu mẫu. */
class BadgeMigrationTest {

    private static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        DataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:v25-badges;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa", "");
        Flyway.configure()
                .dataSource(dataSource)
                .schemas("profile")
                .defaultSchema("profile")
                .locations("classpath:db/migration")
                .load()
                .migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    @Test
    void seedsTwoBadges() {
        assertThat(jdbc.queryForList("select code from profile.badges", String.class))
                .containsExactlyInAnyOrder("JAVA_PROFICIENT", "IOC_COMPLETED");
    }

    @Test
    void seedRulesAreParsable() throws Exception {
        JsonNode java = rule("JAVA_PROFICIENT");
        assertThat(java.get("type").asText()).isNotBlank();
        assertThat(java.get("minScore").asInt()).isEqualTo(85);
        JsonNode ioc = rule("IOC_COMPLETED");
        assertThat(ioc.get("type").asText()).isNotBlank();
        assertThat(ioc.get("minScore").asInt()).isEqualTo(7);
    }

    @Test
    void rejectsDuplicateCode() {
        assertThatThrownBy(() -> jdbc.update(
                "insert into profile.badges (id, code, name, icon, rule) values (?, 'JAVA_PROFICIENT', 'x', 'x', '{}')",
                UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsUnknownBadgeId() {
        assertThatThrownBy(() -> insertUserBadge(UUID.randomUUID(), "2026-12-01T00:00:00Z", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsRevokedBeforeGranted() {
        UUID badge = jdbc.queryForObject("select id from profile.badges limit 1", UUID.class);
        assertThatThrownBy(() -> insertUserBadge(badge, "2026-12-02T00:00:00Z", "2026-12-01T00:00:00Z"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private JsonNode rule(String code) throws Exception {
        String raw = jdbc.queryForObject("select rule from profile.badges where code = ?", String.class, code);
        ObjectMapper mapper = new ObjectMapper();
        JsonNode node = mapper.readTree(raw);
        return node.isTextual() ? mapper.readTree(node.asText()) : node;
    }

    private int insertUserBadge(UUID badgeId, String granted, String revoked) {
        return jdbc.update(
                "insert into profile.user_badges (id, user_id, badge_id, granted_at, revoked_at) values (?, ?, ?, ?::timestamp with time zone, ?::timestamp with time zone)",
                UUID.randomUUID(), UUID.randomUUID(), badgeId, granted, revoked);
    }
}
