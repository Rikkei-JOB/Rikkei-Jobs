package com.rikkei.jobs.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** V5 hạ hạn mức mặc định cũ 50 xuống 30 nhưng không đụng cấu hình quản trị đã lưu. */
class ChatMigrationTest {

    @ParameterizedTest(name = "{0} lượt, quản trị đã lưu = {1} → {2}")
    @CsvSource({"50, false, 30", "50, true, 50", "20, true, 20"})
    void onlyUntouchedDefaultLimitIsLowered(int before, boolean savedByAdmin, int after) {
        DriverManagerDataSource db = new DriverManagerDataSource(
                "jdbc:h2:mem:chatmigration" + before + savedByAdmin + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
                "sa", "");
        JdbcTemplate jdbc = new JdbcTemplate(db);
        Flyway.configure().dataSource(db).schemas("ai").defaultSchema("ai").target("4").load().migrate();
        jdbc.update("insert into ai.ai_config(id, provider, model, temperature, max_tokens, daily_limit_per_user, enabled, "
                + "updated_by, updated_at) values (1, 'MOCK', 'mock', 0.7, 300, ?, true, "
                + (savedByAdmin ? "random_uuid()" : "null") + ", current_timestamp)", before);

        Flyway.configure().dataSource(db).schemas("ai").defaultSchema("ai").load().migrate();

        assertThat(jdbc.queryForObject("select daily_limit_per_user from ai.ai_config", Integer.class)).isEqualTo(after);
    }
}
