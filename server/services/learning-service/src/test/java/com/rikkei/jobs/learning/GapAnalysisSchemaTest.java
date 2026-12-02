package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Kiểm tra các ràng buộc DB của migration V1 (bốn bảng phân tích khoảng thiếu).
 *
 * <p>JdbcTemplate không dùng default_schema của Hibernate nên tên bảng phải kèm tiền tố
 * {@code learning.} (chữ thường do {@code DATABASE_TO_LOWER=TRUE}). Mỗi dòng dùng UUID ngẫu nhiên;
 * {@code @AfterEach} chỉ xoá đúng những dòng test này tạo để không đụng seed V2.
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class GapAnalysisSchemaTest {

    @Autowired JdbcTemplate jdbc;

    // Theo dõi các dòng đã tạo để xoá theo thứ tự gap_results → candidate_targets → position_skills → target_positions.
    private final List<Object[]> gapResultKeys = new ArrayList<>();
    private final List<UUID> candidateUserIds = new ArrayList<>();
    private final List<Object[]> positionSkillKeys = new ArrayList<>();
    private final List<UUID> positionIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Object[] k : gapResultKeys) {
            jdbc.update(
                    "DELETE FROM learning.gap_results WHERE user_id = ? AND target_type = ? AND target_id = ? AND skill_id = ?",
                    k);
        }
        for (UUID userId : candidateUserIds) {
            jdbc.update("DELETE FROM learning.candidate_targets WHERE user_id = ?", userId);
        }
        for (Object[] k : positionSkillKeys) {
            jdbc.update(
                    "DELETE FROM learning.position_skills WHERE position_id = ? AND skill_id = ?", k);
        }
        for (UUID id : positionIds) {
            jdbc.update("DELETE FROM learning.target_positions WHERE id = ?", id);
        }
    }

    // --- candidate_targets ---

    @Test
    void candidateTargetRejectsBothNull() {
        UUID userId = UUID.randomUUID();
        assertThatThrownBy(() -> insertCandidateTarget(userId, null, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void candidateTargetRejectsBothSet() {
        UUID positionId = newPosition();
        UUID userId = UUID.randomUUID();
        assertThatThrownBy(() -> insertCandidateTarget(userId, positionId, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void candidateTargetAcceptsPositionOnly() {
        UUID positionId = newPosition();
        UUID userId = UUID.randomUUID();
        assertThatCode(() -> insertCandidateTarget(userId, positionId, null)).doesNotThrowAnyException();
        assertThat(countCandidate(userId)).isEqualTo(1);
    }

    @Test
    void candidateTargetAcceptsJobOnly() {
        UUID userId = UUID.randomUUID();
        assertThatCode(() -> insertCandidateTarget(userId, null, UUID.randomUUID()))
                .doesNotThrowAnyException();
        assertThat(countCandidate(userId)).isEqualTo(1);
    }

    @Test
    void candidateTargetRejectsUnknownPositionId() {
        UUID userId = UUID.randomUUID();
        assertThatThrownBy(() -> insertCandidateTarget(userId, UUID.randomUUID(), null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void candidateTargetAllowsOneRowPerUser() {
        UUID positionId = newPosition();
        UUID userId = UUID.randomUUID();
        insertCandidateTarget(userId, positionId, null);
        assertThatThrownBy(() -> insertCandidateTarget(userId, positionId, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // --- target_positions / position_skills ---

    @Test
    void positionCodeIsUnique() {
        String code = "POS-" + UUID.randomUUID();
        insertPosition(UUID.randomUUID(), code);
        assertThatThrownBy(() -> insertPosition(UUID.randomUUID(), code))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @CsvSource({"0,false", "1,true", "100,true", "101,false"})
    void positionSkillMinScoreMustBeBetween1And100(int minScore, boolean accepted) {
        UUID positionId = newPosition();
        UUID skillId = UUID.randomUUID();
        if (accepted) {
            assertThatCode(() -> insertPositionSkill(positionId, skillId, true, minScore))
                    .doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> insertPositionSkill(positionId, skillId, true, minScore))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Test
    void positionSkillRejectsUnknownPositionId() {
        assertThatThrownBy(
                        () -> insertPositionSkill(UUID.randomUUID(), UUID.randomUUID(), true, 50))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // --- gap_results ---

    @Test
    void gapResultRejectsNegativeGap() {
        UUID userId = UUID.randomUUID();
        assertThatThrownBy(
                        () ->
                                insertGapResult(
                                        userId,
                                        "POSITION",
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        true,
                                        70,
                                        new BigDecimal("50.00"),
                                        new BigDecimal("-1.00")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void gapResultAcceptsZeroGapWhenCurrentAboveRequired() {
        UUID userId = UUID.randomUUID();
        assertThatCode(
                        () ->
                                insertGapResult(
                                        userId,
                                        "POSITION",
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        true,
                                        70,
                                        new BigDecimal("82.06"),
                                        new BigDecimal("0.00")))
                .doesNotThrowAnyException();
    }

    @Test
    void gapResultRejectsUnknownTargetType() {
        UUID userId = UUID.randomUUID();
        assertThatThrownBy(
                        () ->
                                insertGapResult(
                                        userId,
                                        "OTHER",
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        true,
                                        70,
                                        new BigDecimal("50.00"),
                                        new BigDecimal("20.00")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void gapResultRejectsDuplicateKey() {
        UUID userId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        insertGapResult(
                userId, "JOB", targetId, skillId, false, 60, new BigDecimal("40.00"), new BigDecimal("20.00"));
        assertThatThrownBy(
                        () ->
                                insertGapResult(
                                        userId,
                                        "JOB",
                                        targetId,
                                        skillId,
                                        false,
                                        60,
                                        new BigDecimal("40.00"),
                                        new BigDecimal("20.00")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // --- helpers: ghi lại id sau khi insert thành công (insert lỗi sẽ ném trước khi ghi) ---

    private UUID newPosition() {
        UUID id = UUID.randomUUID();
        insertPosition(id, "POS-" + UUID.randomUUID());
        return id;
    }

    private void insertPosition(UUID id, String code) {
        jdbc.update(
                "INSERT INTO learning.target_positions (id, code, name, description) VALUES (?, ?, ?, ?)",
                id,
                code,
                "Vị trí " + code,
                "Mô tả vị trí");
        positionIds.add(id);
    }

    private void insertPositionSkill(UUID positionId, UUID skillId, boolean mandatory, int minScore) {
        jdbc.update(
                "INSERT INTO learning.position_skills (position_id, skill_id, mandatory, min_score) VALUES (?, ?, ?, ?)",
                positionId,
                skillId,
                mandatory,
                minScore);
        positionSkillKeys.add(new Object[] {positionId, skillId});
    }

    private void insertCandidateTarget(UUID userId, UUID positionId, UUID jobId) {
        jdbc.update(
                "INSERT INTO learning.candidate_targets (user_id, position_id, job_id, chosen_at) VALUES (?, ?, ?, ?)",
                userId,
                positionId,
                jobId,
                OffsetDateTime.now());
        candidateUserIds.add(userId);
    }

    private void insertGapResult(
            UUID userId,
            String targetType,
            UUID targetId,
            UUID skillId,
            boolean mandatory,
            int required,
            BigDecimal current,
            BigDecimal gap) {
        jdbc.update(
                "INSERT INTO learning.gap_results (user_id, target_type, target_id, skill_id, mandatory, required, \"current\", gap, computed_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                userId,
                targetType,
                targetId,
                skillId,
                mandatory,
                required,
                current,
                gap,
                OffsetDateTime.now());
        gapResultKeys.add(new Object[] {userId, targetType, targetId, skillId});
    }

    private int countCandidate(UUID userId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM learning.candidate_targets WHERE user_id = ?", Integer.class, userId);
    }
}
