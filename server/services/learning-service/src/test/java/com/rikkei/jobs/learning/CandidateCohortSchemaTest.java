package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Kiểm tra ràng buộc DB của migration V6 ({@code candidate_cohorts}, bản sao lớp/khoá từ profile-service).
 *
 * <p>JdbcTemplate không dùng default_schema của Hibernate nên tên bảng kèm tiền tố {@code learning.}.
 * Mỗi test dùng UUID ngẫu nhiên và {@code @AfterEach} chỉ xoá đúng các dòng do test tạo.
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class CandidateCohortSchemaTest {

    @Autowired JdbcTemplate jdbc;

    private final List<UUID> userIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (UUID id : userIds) {
            jdbc.update("DELETE FROM learning.candidate_cohorts WHERE user_id = ?", id);
        }
    }

    @Test
    void insertsAndReadsRow() {
        UUID userId = UUID.randomUUID();
        insert(userId, "Nguyễn Văn A", "LOP-01", "Khoá Java");

        String className =
                jdbc.queryForObject(
                        "SELECT class_code FROM learning.candidate_cohorts WHERE user_id = ?",
                        String.class,
                        userId);
        String fullName =
                jdbc.queryForObject(
                        "SELECT full_name FROM learning.candidate_cohorts WHERE user_id = ?",
                        String.class,
                        userId);
        assertThat(className).isEqualTo("LOP-01");
        assertThat(fullName).isEqualTo("Nguyễn Văn A");
    }

    @Test
    void rejectsDuplicateUserId() {
        UUID userId = UUID.randomUUID();
        insert(userId, "Nguyễn Văn A", "LOP-01", "Khoá Java");

        assertThatThrownBy(() -> insert(userId, "Trần Văn B", "LOP-02", "Khoá Web"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsNullClassCode() {
        assertThatThrownBy(() -> insert(UUID.randomUUID(), "Nguyễn Văn A", null, "Khoá Java"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void indexOnClassAndCourseExists() {
        Integer count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.indexes"
                                + " WHERE LOWER(table_name) = 'candidate_cohorts'"
                                + " AND LOWER(index_name) = 'idx_candidate_cohorts_class_course'",
                        Integer.class);
        assertThat(count).isPositive();
    }

    private void insert(UUID userId, String fullName, String classCode, String courseName) {
        jdbc.update(
                "INSERT INTO learning.candidate_cohorts"
                        + " (user_id, full_name, class_code, course_name, synced_at)"
                        + " VALUES (?, ?, ?, ?, ?)",
                userId,
                fullName,
                classCode,
                courseName,
                OffsetDateTime.now());
        userIds.add(userId);
    }
}
