package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationTemplate;
import com.rikkei.jobs.assessment.entity.SelfAssessment;
import com.rikkei.jobs.assessment.entity.SelfAssessmentLock;
import com.rikkei.jobs.assessment.entity.SelfAssessmentScore;
import com.rikkei.jobs.assessment.entity.SelfAssessmentScoreId;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentLockRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentRepository;
import com.rikkei.jobs.assessment.repository.SelfAssessmentScoreRepository;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Kiểm tra migration V4 (bảng tự đánh giá, bảng khoá, cột mã vị trí của mẫu phiếu) chạy trên H2
 * (MODE=PostgreSQL) với ddl-auto=validate. Dùng JdbcTemplate để chèn/đọc thẳng; tên bảng qua tiền
 * tố assessment. như EvaluationSchemaTest.
 */
@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg02_m2_schema;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class SelfAssessmentSchemaTest {

    /** Mẫu phiếu có sẵn từ seed V2. */
    private static final UUID TEMPLATE_ID = UUID.fromString("a1000000-0000-0000-0000-000000000001");
    /** skill_id là UUID danh mục của profile-service. Giá trị cố định để ORDER BY tất định (A < B). */
    private static final UUID SKILL_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID SKILL_B = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Autowired JdbcTemplate jdbc;
    @Autowired SelfAssessmentRepository assessments;
    @Autowired SelfAssessmentScoreRepository scores;
    @Autowired SelfAssessmentLockRepository locks;
    @Autowired EvaluationTemplateRepository templates;
    @Autowired TestEntityManager em;

    private SelfAssessment newAssessment(UUID userId, Instant at) {
        SelfAssessment a = new SelfAssessment();
        a.setUserId(userId);
        a.setTemplateId(TEMPLATE_ID);
        a.setSubmittedAt(at);
        return assessments.saveAndFlush(a);
    }

    private UUID insertAssessment(UUID userId) {
        UUID id = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO assessment.self_assessments (id, user_id, template_id, submitted_at) VALUES (?, ?, ?, ?)",
            id, userId, TEMPLATE_ID, OffsetDateTime.now());
        return id;
    }

    @Test
    void selfAssessmentAndScoresInsertAndReadBack() {
        UUID userId = UUID.randomUUID();
        UUID assessmentId = insertAssessment(userId);
        jdbc.update(
            "INSERT INTO assessment.self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
            assessmentId, SKILL_A, 0, "Mới bắt đầu");
        jdbc.update(
            "INSERT INTO assessment.self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
            assessmentId, SKILL_B, 100, "Rất vững");

        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT skill_id, score, note FROM assessment.self_assessment_scores WHERE assessment_id = ? ORDER BY skill_id",
            assessmentId);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("skill_id").toString()).isEqualTo(SKILL_A.toString());
        assertThat(((Number) rows.get(0).get("score")).intValue()).isEqualTo(0);
        assertThat(rows.get(0).get("note")).isEqualTo("Mới bắt đầu");
        assertThat(rows.get(1).get("skill_id").toString()).isEqualTo(SKILL_B.toString());
        assertThat(((Number) rows.get(1).get("score")).intValue()).isEqualTo(100);

        Integer userCount = jdbc.queryForObject(
            "SELECT COUNT(*) FROM assessment.self_assessments WHERE user_id = ?", Integer.class, userId);
        assertThat(userCount).isEqualTo(1);
    }

    @Test
    void scoreOutsideZeroTo100IsRejected() {
        UUID assessmentId = insertAssessment(UUID.randomUUID());
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO assessment.self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
            assessmentId, SKILL_A, -1, null))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO assessment.self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
            assessmentId, SKILL_B, 101, null))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void duplicateSkillInSameAssessmentIsRejected() {
        UUID assessmentId = insertAssessment(UUID.randomUUID());
        jdbc.update(
            "INSERT INTO assessment.self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
            assessmentId, SKILL_A, 50, null);
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO assessment.self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
            assessmentId, SKILL_A, 60, null))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unknownTemplateIsRejected() {
        UUID unknownTemplate = UUID.randomUUID();
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO assessment.self_assessments (id, user_id, template_id, submitted_at) VALUES (?, ?, ?, ?)",
            UUID.randomUUID(), UUID.randomUUID(), unknownTemplate, OffsetDateTime.now()))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingAssessmentCascadesToScores() {
        UUID assessmentId = insertAssessment(UUID.randomUUID());
        jdbc.update(
            "INSERT INTO assessment.self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
            assessmentId, SKILL_A, 70, null);
        jdbc.update(
            "INSERT INTO assessment.self_assessment_scores (assessment_id, skill_id, score, note) VALUES (?, ?, ?, ?)",
            assessmentId, SKILL_B, 80, null);

        jdbc.update("DELETE FROM assessment.self_assessments WHERE id = ?", assessmentId);

        Integer remaining = jdbc.queryForObject(
            "SELECT COUNT(*) FROM assessment.self_assessment_scores WHERE assessment_id = ?",
            Integer.class, assessmentId);
        assertThat(remaining).isEqualTo(0);
    }

    @Test
    void lockRowIsUniquePerUser() {
        UUID userId = UUID.randomUUID();
        jdbc.update("INSERT INTO assessment.self_assessment_locks (user_id) VALUES (?)", userId);
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO assessment.self_assessment_locks (user_id) VALUES (?)", userId))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void templatesHaveNullableTargetPositionCode() {
        // Cột cho phép null: mẫu phỏng vấn chung (…0002) không gắn mã vị trí sau khi V5 seed.
        List<Map<String, Object>> nullRows = jdbc.queryForList(
            "SELECT id FROM assessment.evaluation_templates WHERE target_position_code IS NULL");
        assertThat(nullRows).extracting(row -> row.get("id").toString())
            .contains("a1000000-0000-0000-0000-000000000002");
    }

    @Test
    void entitiesMapToSchema() {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        SelfAssessment older = newAssessment(userId, now.minusSeconds(3600));
        SelfAssessment newer = newAssessment(userId, now);
        scores.save(new SelfAssessmentScore(new SelfAssessmentScoreId(newer.getId(), SKILL_A), 40, "ghi chú"));
        scores.save(new SelfAssessmentScore(new SelfAssessmentScoreId(newer.getId(), SKILL_B), 90, null));
        em.flush();
        em.clear();

        List<SelfAssessmentScore> read = scores.findByIdAssessmentId(newer.getId());
        assertThat(read).hasSize(2);
        assertThat(read).extracting(x -> x.getId().getSkillId()).containsExactlyInAnyOrder(SKILL_A, SKILL_B);
        assertThat(read).filteredOn(x -> x.getId().getSkillId().equals(SKILL_A))
            .singleElement().satisfies(x -> {
                assertThat(x.getScore()).isEqualTo(40);
                assertThat(x.getNote()).isEqualTo("ghi chú");
            });
        assertThat(scores.findByIdAssessmentId(older.getId())).isEmpty();
        assertThat(assessments.findFirstByUserIdOrderBySubmittedAtDesc(userId))
            .get().extracting(SelfAssessment::getId).isEqualTo(newer.getId());
    }

    @Test
    void existsByTemplateIdIsTrueOnlyForUsedTemplate() {
        UUID otherTemplate = UUID.fromString("a1000000-0000-0000-0000-000000000002");
        assertThat(assessments.existsByTemplateId(TEMPLATE_ID)).isFalse();
        newAssessment(UUID.randomUUID(), Instant.now());
        assertThat(assessments.existsByTemplateId(TEMPLATE_ID)).isTrue();
        assertThat(assessments.existsByTemplateId(otherTemplate)).isFalse();
    }

    @Test
    void lockRepositoryFindsRowForUpdate() {
        UUID userId = UUID.randomUUID();
        assertThat(locks.findForUpdateByUserId(userId)).isEmpty();
        locks.saveAndFlush(new SelfAssessmentLock(userId));
        assertThat(locks.findForUpdateByUserId(userId)).isPresent();
    }

    @Test
    void templateTargetPositionCodePersists() {
        EvaluationTemplate t = new EvaluationTemplate(null, "Mẫu có mã", "Backend", EvaluationContext.INTERNSHIP, true);
        t.setTargetPositionCode("JAVA_BACKEND");
        UUID id = templates.saveAndFlush(t).getId();
        em.clear();
        assertThat(templates.findById(id)).get()
            .extracting(EvaluationTemplate::getTargetPositionCode).isEqualTo("JAVA_BACKEND");
    }

    @Test
    void fiveArgTemplateConstructorStillWorks() {
        EvaluationTemplate t = new EvaluationTemplate(UUID.randomUUID(), "x", "y", EvaluationContext.INTERVIEW, true);
        assertThat(t.getTargetPositionCode()).isNull();
    }
}
