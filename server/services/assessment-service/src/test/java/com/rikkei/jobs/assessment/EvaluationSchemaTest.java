package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.assessment.entity.Evaluation;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationCriterion;
import com.rikkei.jobs.assessment.entity.EvaluationScore;
import com.rikkei.jobs.assessment.entity.EvaluationScoreId;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.repository.EvaluationCriterionRepository;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationScoreRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

/** Kiểm tra migration V1/V2 chạy trên H2 (MODE=PostgreSQL), seed đúng và entity ánh xạ khớp schema. */
@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:assessment;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class EvaluationSchemaTest {

    /** Các mã trong docs/conventions.md mục 6 mà seed được phép dùng. */
    private static final Set<String> CATALOG = Set.of(
        "JAVA", "SPRING_BOOT", "SQL", "GIT", "REST_API", "HTML_CSS", "JAVASCRIPT", "REACTJS", "DOCKER",
        "TESTING", "LINUX", "OOP", "DSA", "CLEAN_CODE", "TEAMWORK", "COMMUNICATION", "AGILE", "SECURITY", "CLOUD");

    @Autowired EvaluationTemplateRepository templates;
    @Autowired EvaluationCriterionRepository criteria;
    @Autowired EvaluationRepository evaluations;
    @Autowired EvaluationScoreRepository scores;
    @Autowired TestEntityManager em;

    @Test
    void seedsPositionTemplates() {
        assertThat(templates.findByActiveTrueAndContext(EvaluationContext.INTERNSHIP))
            .extracting(EvaluationTemplate::getName)
            .containsExactlyInAnyOrder(
                "Java Backend – Thực tập",
                "Frontend ReactJS – Thực tập",
                "Tester – Thực tập",
                "Fullstack – Thực tập");
        assertThat(templates.findByActiveTrueAndContext(EvaluationContext.INTERVIEW))
            .extracting(EvaluationTemplate::getName).containsExactly("Phỏng vấn kỹ thuật chung");
    }

    @Test
    void javaBackendTemplateHasFiveCriteriaWithCatalogSkillCodes() {
        EvaluationTemplate t = templates.findById(UUID.fromString("a1000000-0000-0000-0000-000000000001")).orElseThrow();
        List<EvaluationCriterion> list = criteria.findByTemplateId(t.getId());
        assertThat(list).hasSize(5);
        assertThat(list).extracting(EvaluationCriterion::getSkillCode)
            .containsExactlyInAnyOrder("JAVA", "SPRING_BOOT", "SQL", "GIT", "TEAMWORK")
            .allMatch(CATALOG::contains);
        assertThat(list).allSatisfy(c -> assertThat(c.getWeight()).isEqualByComparingTo("1.0"));
    }

    @Test
    void savesAndReadsBackEvaluationWithScore() {
        EvaluationTemplate t = templates.findById(UUID.fromString("a1000000-0000-0000-0000-000000000001")).orElseThrow();
        EvaluationCriterion c = criteria.findByTemplateId(t.getId()).get(0);

        Evaluation e = new Evaluation();
        e.setTemplateId(t.getId());
        e.setUserId(UUID.randomUUID());
        e.setMentorId(UUID.randomUUID());
        e.setContext(EvaluationContext.INTERNSHIP);
        e.setOverallComment("Tiến bộ tốt");
        Evaluation saved = evaluations.saveAndFlush(e);
        scores.saveAndFlush(new EvaluationScore(new EvaluationScoreId(saved.getId(), c.getId()), 85, "Vững"));
        em.clear();

        Evaluation found = evaluations.findById(saved.getId()).orElseThrow();
        assertThat(found.getStatus()).isEqualTo(EvaluationStatus.DRAFT);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getOverallComment()).isEqualTo("Tiến bộ tốt");
        List<EvaluationScore> read = scores.findByIdEvaluationId(saved.getId());
        assertThat(read).hasSize(1);
        assertThat(read.get(0).getScore()).isEqualTo(85);
        assertThat(read.get(0).getId().getCriterionId()).isEqualTo(c.getId());
    }
}
