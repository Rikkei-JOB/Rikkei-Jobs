package com.rikkei.jobs.profile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import static org.assertj.core.api.Assertions.assertThat;

class ItSkillCatalogMigrationTest {

    private static final UUID REMOVED_ENGLISH_ID = UUID.fromString("00000000-0000-0000-0001-000000000017");
    private static final UUID JAVA_SKILL_ID = UUID.fromString("00000000-0000-0000-0001-000000000001");

    // Danh sách 26 kỹ năng IT mới theo bảng dữ liệu chuẩn của M3 (id từ 21 đến 46)
    private static final List<ExpectedSkill> EXPECTED_NEW_SKILLS = List.of(
            skill("00000000-0000-0000-0001-000000000021", "PYTHON", "Python", "Backend"),
            skill("00000000-0000-0000-0001-000000000022", "NODEJS", "Node.js", "Backend"),
            skill("00000000-0000-0000-0001-000000000023", "CSHARP_DOTNET", "C#/.NET", "Backend"),
            skill("00000000-0000-0000-0001-000000000024", "PHP", "PHP", "Backend"),
            skill("00000000-0000-0000-0001-000000000025", "GO", "Go", "Backend"),
            skill("00000000-0000-0000-0001-000000000026", "HIBERNATE_JPA", "Hibernate/JPA", "Backend"),
            skill("00000000-0000-0000-0001-000000000027", "MICROSERVICES", "Microservices", "Backend"),
            skill("00000000-0000-0000-0001-000000000028", "GRAPHQL", "GraphQL", "Backend"),
            skill("00000000-0000-0000-0001-000000000029", "TYPESCRIPT", "TypeScript", "Frontend"),
            skill("00000000-0000-0000-0001-000000000030", "NEXTJS", "Next.js", "Frontend"),
            skill("00000000-0000-0000-0001-000000000031", "VUEJS", "Vue.js", "Frontend"),
            skill("00000000-0000-0000-0001-000000000032", "ANGULAR", "Angular", "Frontend"),
            skill("00000000-0000-0000-0001-000000000033", "TAILWIND_CSS", "Tailwind CSS", "Frontend"),
            skill("00000000-0000-0000-0001-000000000034", "REDUX", "Redux", "Frontend"),
            skill("00000000-0000-0000-0001-000000000035", "POSTGRESQL", "PostgreSQL", "Database"),
            skill("00000000-0000-0000-0001-000000000036", "MYSQL", "MySQL", "Database"),
            skill("00000000-0000-0000-0001-000000000037", "MONGODB", "MongoDB", "Database"),
            skill("00000000-0000-0000-0001-000000000038", "REDIS", "Redis", "Database"),
            skill("00000000-0000-0000-0001-000000000039", "CI_CD", "CI/CD", "DevOps"),
            skill("00000000-0000-0000-0001-000000000040", "KUBERNETES", "Kubernetes", "DevOps"),
            skill("00000000-0000-0000-0001-000000000041", "AWS", "AWS", "DevOps"),
            skill("00000000-0000-0000-0001-000000000042", "NGINX", "Nginx", "DevOps"),
            skill("00000000-0000-0000-0001-000000000043", "JENKINS", "Jenkins", "DevOps"),
            skill("00000000-0000-0000-0001-000000000044", "DESIGN_PATTERNS", "Design Patterns", "Foundations"),
            skill("00000000-0000-0000-0001-000000000045", "PROBLEM_SOLVING", "Giải quyết vấn đề", "Foundations"),
            skill("00000000-0000-0000-0001-000000000046", "KOTLIN_ANDROID", "Kotlin/Android", "Mobile")
    );

    @Test
    void addsTwentySixItSkillsWithFixedIdsAndGroups() {
        var dataSource = newDataSource("it-skills-fixed-ids");
        migrateAll(dataSource);
        var jdbc = new JdbcTemplate(dataSource);

        for (ExpectedSkill expected : EXPECTED_NEW_SKILLS) {
            List<SkillColumns> rows = jdbc.query(
                    "select code, name, skill_group from profile.skills where id = ?",
                    (rs, rowNum) -> new SkillColumns(
                            rs.getString("code"),
                            rs.getString("name"),
                            rs.getString("skill_group")
                    ),
                    expected.id()
            );
            assertThat(rows)
                    .as("Kỹ năng %s (%s)", expected.code(), expected.id())
                    .containsExactly(new SkillColumns(expected.code(), expected.name(), expected.group()));

            Boolean active = jdbc.queryForObject(
                    "select active from profile.skills where id = ?",
                    Boolean.class,
                    expected.id()
            );
            assertThat(active)
                    .as("Cột active của kỹ năng %s", expected.code())
                    .isTrue();
        }

        assertThat(jdbc.queryForObject("select count(*) from profile.skills", Integer.class))
                .isEqualTo(45);
    }

    @Test
    void upgradeFromV17KeepsExistingSkillsUntouched() {
        var dataSource = newDataSource("it-skills-upgrade-v17");
        migrateTo(dataSource, "17");
        var jdbc = new JdbcTemplate(dataSource);

        List<SkillSnapshot> existingBeforeUpgrade = jdbc.query(
                "select id, code, name, skill_group from profile.skills order by id",
                (rs, rowNum) -> new SkillSnapshot(
                        rs.getObject("id", UUID.class),
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getString("skill_group")
                )
        );
        assertThat(existingBeforeUpgrade).hasSize(19);

        UUID evidenceId = UUID.randomUUID();
        jdbc.update(
                "insert into profile.skill_evidences "
                        + "(id, user_id, skill_id, source, source_ref, title, score, weight, recorded_at, verified) "
                        + "values (?, ?, ?, 'SELF', 'upgrade-v17-test', 'Bằng chứng Java', 80, 1, CURRENT_TIMESTAMP, FALSE)",
                evidenceId,
                UUID.randomUUID(),
                JAVA_SKILL_ID
        );

        migrateAll(dataSource);

        List<SkillSnapshot> allAfterUpgrade = jdbc.query(
                "select id, code, name, skill_group from profile.skills order by id",
                (rs, rowNum) -> new SkillSnapshot(
                        rs.getObject("id", UUID.class),
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getString("skill_group")
                )
        );

        assertThat(allAfterUpgrade).containsAll(existingBeforeUpgrade);
        assertThat(jdbc.queryForObject(
                "select skill_id from profile.skill_evidences where id = ?",
                UUID.class,
                evidenceId
        )).isEqualTo(JAVA_SKILL_ID);
        assertThat(allAfterUpgrade).hasSize(existingBeforeUpgrade.size() + 26);
    }

    @Test
    void runningTheScriptAgainDoesNotDuplicate() throws IOException {
        // Dùng một kết nối cố định để giữ schema profile khi thực thi trực tiếp script SQL không có tiền tố schema
        var dataSource = new SingleConnectionDataSource(
                h2Url("it-skills-rerun-script"),
                "sa",
                "",
                true
        );
        try {
            migrateAll(dataSource);
            var jdbc = new JdbcTemplate(dataSource);
            jdbc.execute("SET SCHEMA profile");

            String script = new ClassPathResource("db/migration/V20__more_it_skills.sql")
                    .getContentAsString(StandardCharsets.UTF_8);

            jdbc.execute(script);
            jdbc.execute(script);

            assertThat(jdbc.queryForObject("select count(*) from profile.skills", Integer.class))
                    .isEqualTo(45);
        } finally {
            dataSource.destroy();
        }
    }

    @Test
    void keepsAnAdminCreatedSkillWithTheSameCode() {
        var dataSource = newDataSource("it-skills-admin-same-code");
        migrateTo(dataSource, "17");
        var jdbc = new JdbcTemplate(dataSource);

        jdbc.update(
                "insert into profile.skills (id, code, name, skill_group) values (?, 'PYTHON', 'Python tùy chỉnh', 'Backend')",
                UUID.randomUUID()
        );

        migrateAll(dataSource);

        assertThat(jdbc.queryForObject(
                "select count(*) from profile.skills where code = 'PYTHON'",
                Integer.class
        )).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select name from profile.skills where code = 'PYTHON'",
                String.class
        )).isEqualTo("Python tùy chỉnh");
        assertThat(jdbc.queryForObject("select count(*) from profile.skills", Integer.class))
                .isEqualTo(45);
    }

    @Test
    void doesNotReuseTheRemovedEnglishId() {
        var dataSource = newDataSource("it-skills-no-english-id");
        migrateAll(dataSource);
        var jdbc = new JdbcTemplate(dataSource);

        assertThat(jdbc.queryForObject(
                "select count(*) from profile.skills where id = ?",
                Integer.class,
                REMOVED_ENGLISH_ID
        )).isZero();
    }

    private static DriverManagerDataSource newDataSource(String dbName) {
        return new DriverManagerDataSource(h2Url(dbName), "sa", "");
    }

    private static String h2Url(String dbName) {
        return "jdbc:h2:mem:" + dbName + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
    }

    private static void migrateAll(DataSource dataSource) {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas("profile")
                .defaultSchema("profile")
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }

    private static void migrateTo(DataSource dataSource, String targetVersion) {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas("profile")
                .defaultSchema("profile")
                .locations("classpath:db/migration")
                .target(targetVersion)
                .load()
                .migrate();
    }

    private static ExpectedSkill skill(String id, String code, String name, String group) {
        return new ExpectedSkill(UUID.fromString(id), code, name, group);
    }

    private record ExpectedSkill(UUID id, String code, String name, String group) { }

    private record SkillColumns(String code, String name, String group) { }

    private record SkillSnapshot(UUID id, String code, String name, String group) { }
}
