package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.entity.CandidateTarget;
import com.rikkei.jobs.learning.entity.GapResult;
import com.rikkei.jobs.learning.entity.GapResultId;
import com.rikkei.jobs.learning.entity.PositionSkillId;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.CandidateTargetRepository;
import com.rikkei.jobs.learning.repository.GapResultRepository;
import com.rikkei.jobs.learning.repository.PositionSkillRepository;
import com.rikkei.jobs.learning.repository.TargetPositionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Kiểm tra entity ánh xạ đúng bốn bảng V1 (ddl-auto: validate khởi động được là điều kiện đầu tiên).
 * Mỗi test chỉ xoá đúng dòng do chính nó tạo, không đụng seed V2.
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class EntityMappingTest {

    private static final UUID JAVA_BACKEND_FRESHER = UUID.fromString("00000000-0000-0000-0004-000000000001");
    private static final UUID SKILL_OOP = UUID.fromString("00000000-0000-0000-0001-000000000013");

    @Autowired TargetPositionRepository positions;
    @Autowired PositionSkillRepository positionSkills;
    @Autowired CandidateTargetRepository candidateTargets;
    @Autowired GapResultRepository gapResults;

    @Test
    void loadsSeededPositionAndItsSkills() {
        var position = positions.findById(JAVA_BACKEND_FRESHER).orElseThrow();
        assertThat(position.getCode()).isEqualTo("JAVA_BACKEND_FRESHER");

        var skill = positionSkills.findById(new PositionSkillId(JAVA_BACKEND_FRESHER, SKILL_OOP)).orElseThrow();
        assertThat(skill.isMandatory()).isTrue();
        assertThat(skill.getMinScore()).isEqualTo(60);
    }

    @Test
    void candidateTargetIsOverwrittenForSameUser() {
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        try {
            candidateTargets.saveAndFlush(new CandidateTarget(userId, JAVA_BACKEND_FRESHER, null, Instant.now()));
            candidateTargets.saveAndFlush(new CandidateTarget(userId, null, jobId, Instant.now()));

            assertThat(candidateTargets.findAll().stream().filter(c -> c.getUserId().equals(userId)).count())
                    .isEqualTo(1);
            var saved = candidateTargets.findById(userId).orElseThrow();
            assertThat(saved.getJobId()).isEqualTo(jobId);
            assertThat(saved.getPositionId()).isNull();
        } finally {
            candidateTargets.deleteById(userId);
        }
    }

    @Test
    void gapResultRoundTripKeepsDecimalScale() {
        UUID userId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        var id = new GapResultId(userId, TargetType.JOB, targetId, SKILL_OOP);
        try {
            gapResults.saveAndFlush(new GapResult(userId, TargetType.JOB, targetId, SKILL_OOP, true, 60,
                    new BigDecimal("82.06"), BigDecimal.ZERO, Instant.now()));

            var saved = gapResults.findById(id).orElseThrow();
            assertThat(saved.getCurrent().compareTo(new BigDecimal("82.06"))).isZero();
            assertThat(saved.getGap().compareTo(BigDecimal.ZERO)).isZero();
            assertThat(saved.getTargetType()).isEqualTo(TargetType.JOB);
        } finally {
            gapResults.deleteById(id);
        }
    }
}
