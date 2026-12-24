package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Kiểm tra dữ liệu seed của migration V2 (bốn vị trí mục tiêu mẫu và kỹ năng yêu cầu).
 *
 * <p>Chỉ ĐỌC các dòng do seed tạo, không xoá hay sửa chúng (không có {@code @AfterEach}).
 * JdbcTemplate không dùng default_schema của Hibernate nên tên bảng kèm tiền tố {@code learning.}
 * (chữ thường do {@code DATABASE_TO_LOWER=TRUE}).
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class PositionSeedTest {

    @Autowired JdbcTemplate jdbc;

    private static final String JAVA_BACKEND = "00000000-0000-0000-0004-000000000001";
    private static final String FRONTEND = "00000000-0000-0000-0004-000000000002";
    private static final String TESTER = "00000000-0000-0000-0004-000000000003";
    private static final String FULLSTACK = "00000000-0000-0000-0004-000000000004";

    private static final List<String> POSITION_IDS =
            List.of(JAVA_BACKEND, FRONTEND, TESTER, FULLSTACK);

    @Test
    void hasExactlyFourPositionsWithFixedIds() {
        assertThat(countPositions()).isEqualTo(4);
        assertThat(codeOf(JAVA_BACKEND)).isEqualTo("JAVA_BACKEND_FRESHER");
        assertThat(codeOf(FRONTEND)).isEqualTo("FRONTEND_REACT_FRESHER");
        assertThat(codeOf(TESTER)).isEqualTo("TESTER");
        assertThat(codeOf(FULLSTACK)).isEqualTo("FULLSTACK");
    }

    @Test
    void skillCountsPerPosition() {
        assertThat(skillCount(JAVA_BACKEND)).isEqualTo(8);
        assertThat(skillCount(FRONTEND)).isEqualTo(7);
        assertThat(skillCount(TESTER)).isEqualTo(7);
        assertThat(skillCount(FULLSTACK)).isEqualTo(9);

        assertThat(mandatoryCount(JAVA_BACKEND)).isEqualTo(6);
        assertThat(mandatoryCount(FRONTEND)).isEqualTo(5);
        assertThat(mandatoryCount(TESTER)).isEqualTo(5);
        assertThat(mandatoryCount(FULLSTACK)).isEqualTo(7);
    }

    @Test
    void everySkillIdIsOneOf19OriginalSkills() {
        // 19 kỹ năng gốc: NN ∈ {01..16, 18, 19, 20}; cố ý không có 17 và không có từ 21 trở đi.
        Set<String> validSkillIds =
                List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 18, 19, 20).stream()
                        .map(nn -> String.format("00000000-0000-0000-0001-0000000000%02d", nn))
                        .collect(Collectors.toSet());

        Set<String> usedSkillIds =
                jdbc
                        .queryForList(
                                "SELECT DISTINCT skill_id FROM learning.position_skills WHERE position_id IN ("
                                        + inClause()
                                        + ")",
                                UUID.class,
                                positionUuids())
                        .stream()
                        .map(UUID::toString)
                        .collect(Collectors.toSet());

        assertThat(usedSkillIds).isNotEmpty();
        assertThat(validSkillIds).containsAll(usedSkillIds);
        assertThat(usedSkillIds).doesNotContain("00000000-0000-0000-0001-000000000017");
        assertThat(usedSkillIds).doesNotContain("00000000-0000-0000-0001-000000000021");
    }

    @Test
    void minScoreIsWithin1To100() {
        Integer min =
                jdbc.queryForObject(
                        "SELECT MIN(min_score) FROM learning.position_skills WHERE position_id IN ("
                                + inClause()
                                + ")",
                        Integer.class,
                        positionUuids());
        Integer max =
                jdbc.queryForObject(
                        "SELECT MAX(min_score) FROM learning.position_skills WHERE position_id IN ("
                                + inClause()
                                + ")",
                        Integer.class,
                        positionUuids());
        assertThat(min).isGreaterThanOrEqualTo(1);
        assertThat(max).isLessThanOrEqualTo(100);
    }

    @Test
    void spotChecks() {
        // Java Backend có OOP (…0013) bắt buộc, 60
        assertThat(mandatoryOf(JAVA_BACKEND, skill(13))).isTrue();
        assertThat(minScoreOf(JAVA_BACKEND, skill(13))).isEqualTo(60);

        // Java Backend có DOCKER (…0011) không bắt buộc, 40
        assertThat(mandatoryOf(JAVA_BACKEND, skill(11))).isFalse();
        assertThat(minScoreOf(JAVA_BACKEND, skill(11))).isEqualTo(40);

        // Tester có COMMUNICATION (…0018) bắt buộc, 60
        assertThat(mandatoryOf(TESTER, skill(18))).isTrue();
        assertThat(minScoreOf(TESTER, skill(18))).isEqualTo(60);

        // Frontend có REACTJS (…0009) bắt buộc, 65
        assertThat(mandatoryOf(FRONTEND, skill(9))).isTrue();
        assertThat(minScoreOf(FRONTEND, skill(9))).isEqualTo(65);
    }

    // --- helpers (chỉ đọc) ---

    private static String skill(int nn) {
        return String.format("00000000-0000-0000-0001-0000000000%02d", nn);
    }

    private String inClause() {
        return POSITION_IDS.stream().map(id -> "?").collect(Collectors.joining(", "));
    }

    private Object[] positionUuids() {
        return POSITION_IDS.stream().map(UUID::fromString).toArray();
    }

    private int countPositions() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM learning.target_positions", Integer.class);
    }

    private String codeOf(String id) {
        return jdbc.queryForObject(
                "SELECT code FROM learning.target_positions WHERE id = ?",
                String.class,
                UUID.fromString(id));
    }

    private int skillCount(String positionId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM learning.position_skills WHERE position_id = ?",
                Integer.class,
                UUID.fromString(positionId));
    }

    private int mandatoryCount(String positionId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM learning.position_skills WHERE position_id = ? AND mandatory = TRUE",
                Integer.class,
                UUID.fromString(positionId));
    }

    private boolean mandatoryOf(String positionId, String skillId) {
        return Boolean.TRUE.equals(
                jdbc.queryForObject(
                        "SELECT mandatory FROM learning.position_skills WHERE position_id = ? AND skill_id = ?",
                        Boolean.class,
                        UUID.fromString(positionId),
                        UUID.fromString(skillId)));
    }

    private int minScoreOf(String positionId, String skillId) {
        return jdbc.queryForObject(
                "SELECT min_score FROM learning.position_skills WHERE position_id = ? AND skill_id = ?",
                Integer.class,
                UUID.fromString(positionId),
                UUID.fromString(skillId));
    }
}
