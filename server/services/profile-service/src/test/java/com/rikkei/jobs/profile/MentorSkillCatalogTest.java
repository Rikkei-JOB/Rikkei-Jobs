package com.rikkei.jobs.profile;

import com.rikkei.jobs.profile.entity.Skill;
import com.rikkei.jobs.profile.repository.SkillRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=${HS01_TEST_DB_URL:jdbc:h2:mem:hs01_catalog;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${HS01_TEST_DB_USER:sa}",
        "spring.datasource.password=${HS01_TEST_DB_PASSWORD:}",
        "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
        "spring.profiles.active=test",
        "spring.jpa.show-sql=false",
        "logging.level.root=WARN"
})
class MentorSkillCatalogTest {

    @Autowired
    private SkillRepository skillRepository;

    private static final Map<String, String> EXPECTED_MENTOR_SKILLS = Map.ofEntries(
            Map.entry("JAVA", "Java"),
            Map.entry("SPRING_BOOT", "Spring Boot"),
            Map.entry("SQL", "SQL"),
            Map.entry("GIT", "Git"),
            Map.entry("REST_API", "REST API"),
            Map.entry("HTML_CSS", "HTML/CSS"),
            Map.entry("JAVASCRIPT", "JavaScript"),
            Map.entry("REACTJS", "ReactJS"),
            Map.entry("DOCKER", "Docker"),
            Map.entry("TESTING", "Kiểm thử phần mềm"),
            Map.entry("LINUX", "Linux"),
            Map.entry("OOP", "Lập trình hướng đối tượng"),
            Map.entry("DSA", "Cấu trúc dữ liệu và giải thuật"),
            Map.entry("CLEAN_CODE", "Clean code"),
            Map.entry("TEAMWORK", "Làm việc nhóm"),
            Map.entry("COMMUNICATION", "Giao tiếp"),
            Map.entry("AGILE", "Agile/Scrum"),
            Map.entry("SECURITY", "Bảo mật"),
            Map.entry("CLOUD", "Điện toán đám mây")
    );

    private static final Map<String, String> NEW_IT_SKILLS = Map.ofEntries(
            Map.entry("PYTHON", "Python"),
            Map.entry("NODEJS", "Node.js"),
            Map.entry("CSHARP_DOTNET", "C#/.NET"),
            Map.entry("PHP", "PHP"),
            Map.entry("GO", "Go"),
            Map.entry("HIBERNATE_JPA", "Hibernate/JPA"),
            Map.entry("MICROSERVICES", "Microservices"),
            Map.entry("GRAPHQL", "GraphQL"),
            Map.entry("TYPESCRIPT", "TypeScript"),
            Map.entry("NEXTJS", "Next.js"),
            Map.entry("VUEJS", "Vue.js"),
            Map.entry("ANGULAR", "Angular"),
            Map.entry("TAILWIND_CSS", "Tailwind CSS"),
            Map.entry("REDUX", "Redux"),
            Map.entry("POSTGRESQL", "PostgreSQL"),
            Map.entry("MYSQL", "MySQL"),
            Map.entry("MONGODB", "MongoDB"),
            Map.entry("REDIS", "Redis"),
            Map.entry("CI_CD", "CI/CD"),
            Map.entry("KUBERNETES", "Kubernetes"),
            Map.entry("AWS", "AWS"),
            Map.entry("NGINX", "Nginx"),
            Map.entry("JENKINS", "Jenkins"),
            Map.entry("DESIGN_PATTERNS", "Design Patterns"),
            Map.entry("PROBLEM_SOLVING", "Giải quyết vấn đề"),
            Map.entry("KOTLIN_ANDROID", "Kotlin/Android")
    );

    @Test
    void catalogKeepsMentorSkillsAndAddsItSkills() {
        var allSkills = skillRepository.findAll();

        Map<String, String> actualMap = allSkills.stream()
                .collect(Collectors.toMap(Skill::getCode, Skill::getName));

        // 19 mã gốc của mentor giữ nguyên tên; mã nháp cũ bị cấm và ENGLISH không quay lại
        assertThat(actualMap).containsAllEntriesOf(EXPECTED_MENTOR_SKILLS);
        assertThat(actualMap).doesNotContainKeys(
                "UNIT_TESTING",
                "DATA_STRUCTURES_ALGORITHMS",
                "ENGLISH"
        );
        assertThat(allSkills)
                .extracting(Skill::getId)
                .doesNotContain(UUID.fromString("00000000-0000-0000-0001-000000000017"));

        // Danh mục có đủ 45 dòng và 45 mã duy nhất (19 mã mentor + 26 mã IT mới)
        assertThat(allSkills).hasSize(45);
        assertThat(actualMap).containsAllEntriesOf(NEW_IT_SKILLS);
        assertThat(actualMap).hasSize(45);

        // Bốn mã được phép xuất hiện lại phải là dòng mới (id từ 21 trở lên, không trùng id cũ bị V4 đổi mã)
        Set<UUID> v4RenamedIds = Set.of(
                UUID.fromString("00000000-0000-0000-0001-000000000008"),
                UUID.fromString("00000000-0000-0000-0001-000000000010"),
                UUID.fromString("00000000-0000-0000-0001-000000000016"),
                UUID.fromString("00000000-0000-0000-0001-000000000020")
        );
        Map<String, Skill> skillByCode = allSkills.stream()
                .collect(Collectors.toMap(Skill::getCode, skill -> skill));

        for (String code : List.of("TYPESCRIPT", "NEXTJS", "CI_CD", "PROBLEM_SOLVING")) {
            assertThat(skillByCode).containsKey(code);
            UUID id = skillByCode.get(code).getId();
            assertThat(id).isNotIn(v4RenamedIds);
            String lastSegment = id.toString().substring(id.toString().lastIndexOf('-') + 1);
            assertThat(Long.parseLong(lastSegment)).isGreaterThanOrEqualTo(21L);
        }
    }
}
