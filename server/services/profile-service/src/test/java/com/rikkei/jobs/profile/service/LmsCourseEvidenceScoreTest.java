package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.profile.dto.LmsCourseEvidenceRequest;
import com.rikkei.jobs.profile.dto.LmsCourseEvidenceResult;
import com.rikkei.jobs.profile.dto.MentorSkillRecord;
import com.rikkei.jobs.profile.dto.SkillProfileView;
import com.rikkei.jobs.profile.entity.EvidenceSource;
import com.rikkei.jobs.profile.entity.SkillEvidence;
import com.rikkei.jobs.profile.repository.SkillEvidenceRepository;
import com.rikkei.jobs.profile.repository.SkillRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Kiểm thử cấp service cho DT-02: điểm kỹ năng tăng/giảm khi ghi bằng chứng khoá học LMS
 * và đồng bộ đêm {@link SkillProfileService#recomputeSkills(UUID)} không xoá bằng chứng này.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:dt02_lms_course_score;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.jwt.secret=dt02_test_secret_at_least_32_bytes_long",
        "logging.level.root=WARN",
        "debug=false"
})
class LmsCourseEvidenceScoreTest {
    private static final String COURSE_TITLE = "Khoá LMS: Java nâng cao";

    @Autowired SkillProfileService service;
    @Autowired SkillRepository skills;
    @Autowired SkillEvidenceRepository evidences;

    @Test
    void importLmsCourseEvidence_higherCourseScore_increasesVerifiedScore() {
        UUID userId = UUID.randomUUID();
        UUID javaSkillId = skillId("JAVA");
        seedJavaBaseScore(userId);

        LmsCourseEvidenceResult result = service.importLmsCourseEvidence(
                userId, courseRequest("DT02:a1", javaSkillId, "90", "1"));

        // Gộp theo nguồn (mặc định LMS 30, MENTOR 25): (90 × 30 + 70 × 25) / (30 + 25) = 4450 / 55 = 80.909091.
        assertThat(result.verifiedScore()).isEqualByComparingTo("80.909091");
        assertThat(verifiedScoreOf(userId, "JAVA")).isEqualByComparingTo("80.909091");
    }

    @Test
    void importLmsCourseEvidence_lowerCourseScore_decreasesVerifiedScore() {
        // Hành vi chủ ý theo thiết kế DT-02: ghi đúng điểm khoá học làm bằng chứng kể cả khi thấp hơn điểm hiện có,
        // không đặt ngưỡng tối thiểu nên điểm xác minh trung bình sẽ giảm.
        UUID userId = UUID.randomUUID();
        UUID javaSkillId = skillId("JAVA");
        seedJavaBaseScore(userId);

        LmsCourseEvidenceResult result = service.importLmsCourseEvidence(
                userId, courseRequest("DT02:a1", javaSkillId, "40", "1"));

        // Gộp theo nguồn (mặc định LMS 30, MENTOR 25): (40 × 30 + 70 × 25) / (30 + 25) = 2950 / 55 = 53.636364.
        assertThat(result.verifiedScore()).isEqualByComparingTo("53.636364");
        assertThat(verifiedScoreOf(userId, "JAVA")).isEqualByComparingTo("53.636364");
    }

    @Test
    void importLmsCourseEvidence_sameSourceRef_updatesScoreWithoutDuplicatingEvidence() {
        UUID userId = UUID.randomUUID();
        UUID javaSkillId = skillId("JAVA");
        seedJavaBaseScore(userId);

        LmsCourseEvidenceResult first = service.importLmsCourseEvidence(
                userId, courseRequest("DT02:a1", javaSkillId, "90", "1"));
        // Lần 1 (LMS 90, MENTOR 70): (90 × 30 + 70 × 25) / (30 + 25) = 4450 / 55 = 80.909091.
        assertThat(first.verifiedScore()).isEqualByComparingTo("80.909091");

        LmsCourseEvidenceResult second = service.importLmsCourseEvidence(
                userId, courseRequest("DT02:a1", javaSkillId, "100", "1"));

        // Lần 2 cập nhật điểm LMS thành 100: (100 × 30 + 70 × 25) / (30 + 25) = 4750 / 55 = 86.363636.
        assertThat(second.verifiedScore()).isEqualByComparingTo("86.363636");
        assertThat(verifiedScoreOf(userId, "JAVA")).isEqualByComparingTo("86.363636");
        List<SkillEvidence> dt02JavaEvidences = evidences.findAllByUserId(userId).stream()
                .filter(e -> javaSkillId.equals(e.getSkillId())
                        && e.getSourceRef() != null
                        && e.getSourceRef().startsWith("DT02:"))
                .toList();
        assertThat(dt02JavaEvidences).singleElement().satisfies(e -> {
            assertThat(e.getSource()).isEqualTo(EvidenceSource.LMS);
            assertThat(e.getSourceRef()).isEqualTo("DT02:a1");
            assertThat(e.getScore()).isEqualByComparingTo("100");
        });
    }

    @Test
    void importLmsCourseEvidence_customWeight_computesWeightedAverage() {
        UUID userId = UUID.randomUUID();
        UUID javaSkillId = skillId("JAVA");
        seedJavaBaseScore(userId);

        LmsCourseEvidenceResult result = service.importLmsCourseEvidence(
                userId, courseRequest("DT02:a1", javaSkillId, "100", "3"));

        // Điểm nguồn LMS (100 × 3 / 3 = 100), MENTOR = 70; gộp theo nguồn: (100 × 30 + 70 × 25) / (30 + 25) = 4750 / 55 = 86.363636.
        assertThat(result.verifiedScore()).isEqualByComparingTo("86.363636");
        assertThat(verifiedScoreOf(userId, "JAVA")).isEqualByComparingTo("86.363636");
    }

    @Test
    void importLmsCourseEvidence_withoutBaseEvidence_setsVerifiedScoreToCourseScore() {
        UUID userId = UUID.randomUUID();
        UUID javaSkillId = skillId("JAVA");

        LmsCourseEvidenceResult result = service.importLmsCourseEvidence(
                userId, courseRequest("DT02:a1", javaSkillId, "90", "1"));

        assertThat(result.verifiedScore()).isEqualByComparingTo("90");
        assertThat(verifiedScoreOf(userId, "JAVA")).isEqualByComparingTo("90");
    }

    @Test
    void recomputeSkills_withoutExternalRecords_preservesCourseEvidenceAndScore() {
        UUID userId = UUID.randomUUID();
        UUID javaSkillId = skillId("JAVA");
        seedJavaBaseScore(userId);
        LmsCourseEvidenceResult written = service.importLmsCourseEvidence(
                userId, courseRequest("DT02:a1", javaSkillId, "90", "1"));
        // Gộp theo nguồn (mặc định LMS 30, MENTOR 25): (90 × 30 + 70 × 25) / (30 + 25) = 4450 / 55 = 80.909091.
        assertThat(written.verifiedScore()).isEqualByComparingTo("80.909091");

        List<SkillProfileView> afterRecompute = service.recomputeSkills(userId);

        assertThat(evidences.findAllByUserId(userId))
                .filteredOn(e -> "DT02:a1".equals(e.getSourceRef()) && javaSkillId.equals(e.getSkillId()))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.getSource()).isEqualTo(EvidenceSource.LMS);
                    assertThat(e.isVerified()).isTrue();
                    assertThat(e.getExternalRecordId()).isNull();
                });
        BigDecimal recomputedJavaScore = afterRecompute.stream()
                .filter(v -> "JAVA".equals(v.skill().code()))
                .findFirst()
                .orElseThrow()
                .verifiedScore();
        assertThat(recomputedJavaScore).isEqualByComparingTo(written.verifiedScore());
        // Sau khi tính lại vẫn giữ điểm gộp theo nguồn: (90 × 30 + 70 × 25) / (30 + 25) = 4450 / 55 = 80.909091.
        assertThat(recomputedJavaScore).isEqualByComparingTo("80.909091");
    }

    @Test
    void importLmsCourseEvidence_forJava_doesNotChangeSqlVerifiedScore() {
        UUID userId = UUID.randomUUID();
        UUID javaSkillId = skillId("JAVA");
        Instant now = Instant.now();
        service.importMentorEvidence(userId, "ev-base", List.of(
                new MentorSkillRecord("JAVA", new BigDecimal("70"), BigDecimal.ONE,
                        "Đánh giá nền JAVA", now, "ev-base:java"),
                new MentorSkillRecord("SQL", new BigDecimal("65"), BigDecimal.ONE,
                        "Đánh giá nền SQL", now, "ev-base:sql")
        ));
        BigDecimal sqlBefore = verifiedScoreOf(userId, "SQL");
        assertThat(sqlBefore).isEqualByComparingTo("65");

        LmsCourseEvidenceResult javaResult = service.importLmsCourseEvidence(
                userId, courseRequest("DT02:a1", javaSkillId, "90", "1"));

        // JAVA gộp theo nguồn (LMS 90, MENTOR 70): (90 × 30 + 70 × 25) / (30 + 25) = 4450 / 55 = 80.909091.
        assertThat(javaResult.verifiedScore()).isEqualByComparingTo("80.909091");
        assertThat(verifiedScoreOf(userId, "JAVA")).isEqualByComparingTo("80.909091");
        assertThat(verifiedScoreOf(userId, "SQL")).isEqualByComparingTo(sqlBefore);
    }

    private UUID skillId(String code) {
        return skills.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy mã kỹ năng: " + code))
                .getId();
    }

    private void seedJavaBaseScore(UUID userId) {
        service.importMentorEvidence(userId, "ev-base", List.of(
                new MentorSkillRecord("JAVA", new BigDecimal("70"), BigDecimal.ONE,
                        "Đánh giá nền JAVA", Instant.now(), "ev-base:java")
        ));
    }

    private static LmsCourseEvidenceRequest courseRequest(String sourceRef, UUID skillId, String score, String weight) {
        return new LmsCourseEvidenceRequest(
                sourceRef,
                skillId,
                COURSE_TITLE,
                new BigDecimal(score),
                new BigDecimal(weight),
                Instant.now()
        );
    }

    private BigDecimal verifiedScoreOf(UUID userId, String skillCode) {
        return service.getSkills(userId).stream()
                .filter(v -> skillCode.equals(v.skill().code()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy điểm kỹ năng: " + skillCode))
                .verifiedScore();
    }
}
