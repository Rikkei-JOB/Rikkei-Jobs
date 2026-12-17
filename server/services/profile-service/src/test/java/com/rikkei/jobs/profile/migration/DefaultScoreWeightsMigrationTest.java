package com.rikkei.jobs.profile.migration;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Kiểm migration V23 đặt lại trọng số nguồn mặc định (DG-03).
 * Dùng Flyway API trực tiếp trên H2 riêng để tách khỏi context Spring.
 */
class DefaultScoreWeightsMigrationTest {

    @Test
    void freshDatabaseGetsNewDefaults() {
        var dataSource = newDataSource("v23-fresh");
        migrateAll(dataSource);

        // DB mới, chưa admin nào sửa → V23 áp trọng số mặc định mới 30/20/25/25.
        assertThat(readWeights(dataSource))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "LMS", 30,
                        "EXAM", 20,
                        "INTERNSHIP", 25,
                        "MENTOR", 25
                ));
    }

    @Test
    void keepsWeightsWhenAdminAlreadyChangedAny() {
        var dataSource = newDataSource("v23-admin-changed");
        // Chạy đến hết V22 (trước V23): seed cũ là LMS 30, EXAM 30, INTERNSHIP 25, MENTOR 15.
        migrateTo(dataSource, "22");

        var jdbc = new JdbcTemplate(dataSource);
        // Admin đã sửa ít nhất một dòng (LMS có updated_by), EXAM đổi giá trị nhưng không gắn updated_by.
        jdbc.update(
                "update profile.score_weights set weight = 40, updated_by = ? where source = 'LMS'",
                UUID.randomUUID()
        );
        jdbc.update("update profile.score_weights set weight = 20 where source = 'EXAM'");

        migrateTo(dataSource, "latest");

        // Vì có ít nhất một dòng updated_by IS NOT NULL, V23 phải giữ nguyên toàn bảng,
        // kể cả dòng MENTOR vẫn updated_by IS NULL (không đụng tới bất kỳ dòng nào).
        assertThat(readWeights(dataSource))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "LMS", 40,
                        "EXAM", 20,
                        "INTERNSHIP", 25,
                        "MENTOR", 15
                ));
    }

    private static Map<String, Integer> readWeights(DataSource dataSource) {
        var jdbc = new JdbcTemplate(dataSource);
        Map<String, Integer> weights = new LinkedHashMap<>();
        jdbc.query(
                "select source, weight from profile.score_weights",
                rs -> {
                    weights.put(rs.getString("source"), rs.getInt("weight"));
                }
        );
        return weights;
    }

    private static DataSource newDataSource(String dbName) {
        return new DriverManagerDataSource(
                "jdbc:h2:mem:" + dbName + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa",
                ""
        );
    }

    private static void migrateAll(DataSource dataSource) {
        flyway(dataSource, null).migrate();
    }

    private static void migrateTo(DataSource dataSource, String targetVersion) {
        flyway(dataSource, targetVersion).migrate();
    }

    private static Flyway flyway(DataSource dataSource, String targetVersion) {
        var config = Flyway.configure()
                .dataSource(dataSource)
                .schemas("profile")
                .defaultSchema("profile")
                .locations("classpath:db/migration");
        if (targetVersion != null) {
            config = config.target(targetVersion);
        }
        return config.load();
    }
}
