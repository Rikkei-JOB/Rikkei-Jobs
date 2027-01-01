package com.rikkei.jobs.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** V7 chuyển key của provider đang dùng từ ai_api_keys sang ai_config. */
class AiKeyMigrationTest {

    @Test
    void keyOfCurrentProviderIsKept() {
        DriverManagerDataSource db = new DriverManagerDataSource(
                "jdbc:h2:mem:aikeymigration;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE", "sa", "");
        JdbcTemplate jdbc = new JdbcTemplate(db);
        Flyway.configure().dataSource(db).schemas("ai").defaultSchema("ai").target("6").load().migrate();
        jdbc.update("insert into ai.ai_config(id, provider, model, temperature, max_tokens, daily_limit_per_user, enabled, "
                + "updated_at) values (1, 'GEMINI', 'm', 0.7, 300, 30, true, current_timestamp)");
        for (String p : new String[] {"GEMINI", "OPENAI"}) {
            jdbc.update("insert into ai.ai_api_keys values (?, ?, 'zz99', random_uuid(), current_timestamp)", p, "enc-" + p);
        }

        Flyway.configure().dataSource(db).schemas("ai").defaultSchema("ai").load().migrate();

        assertThat(jdbc.queryForMap("select provider_name, base_url, key_encrypted, key_last4 from ai.ai_config"))
                .containsEntry("provider_name", "Gemini").containsEntry("key_last4", "zz99")
                .containsEntry("base_url", "https://generativelanguage.googleapis.com/v1beta")
                .extractingByKey("key_encrypted").asString().contains("enc-GEMINI");
    }
}
