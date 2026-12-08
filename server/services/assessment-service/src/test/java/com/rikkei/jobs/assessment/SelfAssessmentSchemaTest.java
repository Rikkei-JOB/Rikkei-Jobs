package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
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
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT target_position_code FROM assessment.evaluation_templates");
        assertThat(rows).isNotEmpty();
        assertThat(rows).allSatisfy(row -> assertThat(row.get("target_position_code")).isNull());
    }
}
