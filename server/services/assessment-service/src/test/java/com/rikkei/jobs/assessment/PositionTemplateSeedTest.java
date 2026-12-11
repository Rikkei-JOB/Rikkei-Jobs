package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.repository.EvaluationCriterionRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

/** Kiểm tra V5 seed mẫu phiếu theo vị trí: gắn mã vị trí và tập tiêu chí đúng kỹ năng bắt buộc. */
@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg02_m2_seed;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PositionTemplateSeedTest {

    /** Các mã trong docs/conventions.md mục 6 mà seed được phép dùng. */
    private static final Set<String> CATALOG = Set.of(
        "JAVA", "SPRING_BOOT", "SQL", "GIT", "REST_API", "HTML_CSS", "JAVASCRIPT", "REACTJS", "DOCKER",
        "TESTING", "LINUX", "OOP", "DSA", "CLEAN_CODE", "TEAMWORK", "COMMUNICATION", "AGILE", "SECURITY", "CLOUD");

    private static final UUID JAVA_BACKEND = UUID.fromString("a1000000-0000-0000-0000-000000000001");
    private static final UUID DEFAULT_INTERVIEW = UUID.fromString("a1000000-0000-0000-0000-000000000002");
    private static final UUID FRONTEND_REACT = UUID.fromString("a1000000-0000-0000-0000-000000000003");
    private static final UUID TESTER = UUID.fromString("a1000000-0000-0000-0000-000000000004");
    private static final UUID FULLSTACK = UUID.fromString("a1000000-0000-0000-0000-000000000005");

    @Autowired EvaluationTemplateRepository templates;
    @Autowired EvaluationCriterionRepository criteria;

    @Test
    void fourTemplatesCarryPositionCodes() {
        Map<String, UUID> codeToId = templates.findAll().stream()
            .filter(t -> t.getTargetPositionCode() != null)
            .collect(Collectors.toMap(EvaluationTemplate::getTargetPositionCode, EvaluationTemplate::getId));

        assertThat(codeToId).containsOnly(
            Map.entry("JAVA_BACKEND_FRESHER", JAVA_BACKEND),
            Map.entry("FRONTEND_REACT_FRESHER", FRONTEND_REACT),
            Map.entry("TESTER", TESTER),
            Map.entry("FULLSTACK", FULLSTACK));
    }

    @Test
    void defaultTemplateHasNoPositionCode() {
        EvaluationTemplate t = templates.findById(DEFAULT_INTERVIEW).orElseThrow();
        assertThat(t.getTargetPositionCode()).isNull();
        assertThat(t.getContext()).isEqualTo(EvaluationContext.INTERVIEW);
    }

    @Test
    void criteriaMatchPositionSkillSets() {
        assertSkillSet(JAVA_BACKEND, "JAVA", "SPRING_BOOT", "SQL", "GIT", "TEAMWORK");
        assertSkillSet(FRONTEND_REACT, "HTML_CSS", "JAVASCRIPT", "REACTJS", "CLEAN_CODE", "GIT");
        assertSkillSet(TESTER, "TESTING", "SQL", "REST_API", "COMMUNICATION", "AGILE");
        assertSkillSet(FULLSTACK, "JAVA", "SPRING_BOOT", "SQL", "JAVASCRIPT", "REACTJS", "REST_API", "GIT");
    }

    private void assertSkillSet(UUID templateId, String... expectedCodes) {
        List<EvaluationCriterion> list = criteria.findByTemplateId(templateId);
        List<String> codes = list.stream().map(EvaluationCriterion::getSkillCode).toList();
        assertThat(codes).containsExactlyInAnyOrder(expectedCodes);
        assertThat(codes).doesNotHaveDuplicates();
        assertThat(codes).allMatch(CATALOG::contains);
        assertThat(list).allSatisfy(c -> assertThat(c.getWeight()).isEqualByComparingTo("1.0"));
    }

    @Test
    void templateNamesAreUniqueIgnoringCase() {
        List<String> lowerNames = templates.findAll().stream()
            .map(t -> t.getName().toLowerCase())
            .toList();
        assertThat(lowerNames).doesNotHaveDuplicates();
    }
}
