package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.entity.SkillLevel;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Kiểm tra dữ liệu seed của migration V4 (10 ánh xạ kỹ năng sang khoá học LMS).
 *
 * <p>Chỉ đọc bảng {@code learning.skill_course_mappings}, không sửa hay xoá dữ liệu seed.
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class CourseMappingSeedTest {

    /** 6 mã khoá học mock đã chốt cho DT-02 (khai báo hằng số trong test, không đọc file mock). */
    private static final Set<String> KNOWN_LMS_COURSE_IDS =
            Set.of(
                    "LMS-C-JAVA-02",
                    "LMS-C-SQL-01",
                    "LMS-C-SPRING-01",
                    "LMS-C-REACT-01",
                    "LMS-C-GIT-01",
                    "LMS-C-DOCKER-01");

    @Autowired JdbcTemplate jdbc;

    @Test
    void hasExactlyTenMappings() {
        Integer count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM learning.skill_course_mappings", Integer.class);
        assertThat(count).isEqualTo(10);
    }

    @Test
    void everySkillIdIsOneOf19OriginalSkills() {
        // 19 kỹ năng gốc: NN thuộc {01..16, 18, 19, 20} (không có 17).
        Set<String> validSkillIds =
                List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 18, 19, 20).stream()
                        .map(nn -> String.format("00000000-0000-0000-0001-0000000000%02d", nn))
                        .collect(Collectors.toSet());

        List<String> seededSkillIds =
                jdbc.queryForList(
                                "SELECT skill_id FROM learning.skill_course_mappings", UUID.class)
                        .stream()
                        .map(UUID::toString)
                        .toList();

        assertThat(seededSkillIds).hasSize(10);
        assertThat(validSkillIds).containsAll(seededSkillIds);
        assertThat(seededSkillIds).doesNotContain("00000000-0000-0000-0001-000000000017");
    }

    @Test
    void everyLmsCourseIdBelongsToSixKnownMockCourses() {
        List<String> courseIds =
                jdbc.queryForList(
                        "SELECT lms_course_id FROM learning.skill_course_mappings", String.class);

        assertThat(courseIds).hasSize(10);
        assertThat(courseIds).allMatch(KNOWN_LMS_COURSE_IDS::contains);
        assertThat(Set.copyOf(courseIds)).containsExactlyInAnyOrderElementsOf(KNOWN_LMS_COURSE_IDS);
    }

    @Test
    void everyCourseNameAndLessonHintIsNotBlank() {
        List<Map<String, Object>> rows =
                jdbc.queryForList(
                        "SELECT course_name, lesson_hint FROM learning.skill_course_mappings");

        assertThat(rows).hasSize(10);
        assertThat(rows)
                .allSatisfy(
                        row -> {
                            assertThat((String) row.get("course_name")).isNotBlank();
                            assertThat((String) row.get("lesson_hint")).isNotBlank();
                        });
    }

    @Test
    void levelFromIsLessThanOrEqualToLevelTo() {
        List<Map<String, Object>> rows =
                jdbc.queryForList(
                        "SELECT level_from, level_to FROM learning.skill_course_mappings");

        assertThat(rows).hasSize(10);
        assertThat(rows)
                .allSatisfy(
                        row -> {
                            SkillLevel from = SkillLevel.valueOf((String) row.get("level_from"));
                            SkillLevel to = SkillLevel.valueOf((String) row.get("level_to"));
                            assertThat(from.ordinal()).isLessThanOrEqualTo(to.ordinal());
                        });
    }

    @Test
    void skillCountsPerCourseMatchExpected() {
        Map<String, Integer> expected =
                Map.of(
                        "LMS-C-JAVA-02", 2,
                        "LMS-C-SPRING-01", 2,
                        "LMS-C-REACT-01", 2,
                        "LMS-C-DOCKER-01", 2,
                        "LMS-C-SQL-01", 1,
                        "LMS-C-GIT-01", 1);

        Map<String, Integer> actual = new HashMap<>();
        jdbc.query(
                "SELECT lms_course_id, COUNT(*) AS cnt FROM learning.skill_course_mappings "
                        + "GROUP BY lms_course_id",
                rs -> {
                    actual.put(rs.getString("lms_course_id"), rs.getInt("cnt"));
                });

        assertThat(actual).isEqualTo(expected);
    }
}
